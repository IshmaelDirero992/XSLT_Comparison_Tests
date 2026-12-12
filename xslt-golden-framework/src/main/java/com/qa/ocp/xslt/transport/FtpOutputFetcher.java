package com.qa.ocp.xslt.transport;

import com.qa.ocp.xslt.config.FrameworkConfig;
import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.apache.commons.net.ftp.FTPReply;
import org.apache.commons.net.ftp.FTPSClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Optional;

/**
 * L3: waits for the flow's output file to land on the FTP server and downloads it in BINARY mode,
 * so line endings and encoding are compared exactly as the partner would receive them.
 *
 * Settings: ftp.host, ftp.port, ftp.user, ftp.password (use env FTP_PASSWORD), ftp.tls (true = FTPS)
 * Per flow (flow.properties): ftp.remote.dir, ftp.file.pattern (glob, e.g. SHIPSTAT_*.csv)
 */
public final class FtpOutputFetcher {

    private static final Logger LOG = LoggerFactory.getLogger(FtpOutputFetcher.class);

    private final FrameworkConfig cfg;

    public FtpOutputFetcher(FrameworkConfig cfg) {
        this.cfg = cfg;
    }

    /** Returns the newest matching file created after {@code since}, waiting up to timeoutMs. */
    public Optional<RemoteFile> await(String remoteDir, String glob, Instant since, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + glob);
        FTPClient ftp = cfg.getBoolean("ftp.tls", false) ? new FTPSClient() : new FTPClient();
        try {
            ftp.setConnectTimeout(15_000);
            ftp.connect(cfg.require("ftp.host"), cfg.getInt("ftp.port", 21));
            if (!FTPReply.isPositiveCompletion(ftp.getReplyCode())) {
                throw new IllegalStateException("FTP server refused connection: " + ftp.getReplyString());
            }
            if (!ftp.login(cfg.require("ftp.user"), cfg.get("ftp.password", ""))) {
                throw new IllegalStateException("FTP login failed for user " + cfg.get("ftp.user"));
            }
            if (ftp instanceof FTPSClient ftps) {
                ftps.execPBSZ(0);
                ftps.execPROT("P");
            }
            ftp.enterLocalPassiveMode();
            ftp.setFileType(FTP.BINARY_FILE_TYPE);

            while (System.currentTimeMillis() < deadline) {
                FTPFile[] files = ftp.listFiles(remoteDir);
                Optional<FTPFile> newest = Arrays.stream(files == null ? new FTPFile[0] : files)
                        .filter(FTPFile::isFile)
                        .filter(f -> matcher.matches(Path.of(f.getName())))
                        .filter(f -> f.getTimestamp() == null
                                || !f.getTimestamp().toInstant().isBefore(since.minusSeconds(cfg.getInt("ftp.clock.skew.seconds", 120))))
                        .max(Comparator.comparing(f -> f.getTimestamp() == null ? 0L : f.getTimestamp().getTimeInMillis()));
                if (newest.isPresent()) {
                    String path = remoteDir.endsWith("/") ? remoteDir + newest.get().getName()
                            : remoteDir + "/" + newest.get().getName();
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    if (!ftp.retrieveFile(path, out)) {
                        throw new IllegalStateException("Cannot download " + path + ": " + ftp.getReplyString());
                    }
                    LOG.info("Downloaded {} ({} bytes)", path, out.size());
                    return Optional.of(new RemoteFile(newest.get().getName(), out.toByteArray()));
                }
                Thread.sleep(cfg.getInt("ftp.poll.ms", 2000));
            }
            return Optional.empty();
        } catch (IOException e) {
            throw new IllegalStateException("FTP error: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } finally {
            try {
                if (ftp.isConnected()) {
                    ftp.logout();
                    ftp.disconnect();
                }
            } catch (IOException ignored) {
                // nothing useful to do
            }
        }
    }

    public record RemoteFile(String name, byte[] content) { }
}
