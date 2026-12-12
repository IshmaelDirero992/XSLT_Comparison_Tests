package com.qa.ocp.xslt.transport;

import com.ibm.mq.MQException;
import com.ibm.mq.MQGetMessageOptions;
import com.ibm.mq.MQMessage;
import com.ibm.mq.MQPutMessageOptions;
import com.ibm.mq.MQQueue;
import com.ibm.mq.MQQueueManager;
import com.ibm.mq.constants.MQConstants;
import com.qa.ocp.xslt.config.FrameworkConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Hashtable;

/**
 * Thin wrapper over IBM MQ classes for Java, used for L2 runs against the OCP queue manager.
 *
 * Settings (config/*.properties, -D, or environment variables):
 *   mq.host, mq.port, mq.channel, mq.qmgr          connection
 *   mq.user, mq.password                           use env vars MQ_USER / MQ_PASSWORD - never commit passwords
 *   mq.ssl.cipher                                  e.g. TLS_AES_256_GCM_SHA384 (leave empty for no TLS)
 *
 * Messages are read WITHOUT MQ data conversion, so the bytes and CCSID are exactly what the flow produced.
 */
public final class MqClient implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(MqClient.class);

    private final MQQueueManager qmgr;

    public MqClient(FrameworkConfig cfg) {
        Hashtable<String, Object> props = new Hashtable<>();
        props.put(MQConstants.HOST_NAME_PROPERTY, cfg.require("mq.host"));
        props.put(MQConstants.PORT_PROPERTY, cfg.getInt("mq.port", 1414));
        props.put(MQConstants.CHANNEL_PROPERTY, cfg.require("mq.channel"));
        props.put(MQConstants.TRANSPORT_PROPERTY, MQConstants.TRANSPORT_MQSERIES_CLIENT);
        String user = cfg.get("mq.user");
        if (user != null && !user.isEmpty()) {
            props.put(MQConstants.USER_ID_PROPERTY, user);
            props.put(MQConstants.PASSWORD_PROPERTY, cfg.get("mq.password", ""));
            props.put(MQConstants.USE_MQCSP_AUTHENTICATION_PROPERTY, true);
        }
        String cipher = cfg.get("mq.ssl.cipher");
        if (cipher != null && !cipher.isEmpty()) {
            props.put(MQConstants.SSL_CIPHER_SUITE_PROPERTY, cipher);
        }
        String qm = cfg.require("mq.qmgr");
        try {
            this.qmgr = new MQQueueManager(qm, props);
            LOG.info("Connected to queue manager {} at {}:{}", qm, props.get(MQConstants.HOST_NAME_PROPERTY),
                    props.get(MQConstants.PORT_PROPERTY));
        } catch (MQException e) {
            throw new IllegalStateException("Cannot connect to queue manager " + qm + " (reason "
                    + e.getReason() + "). Check host, port, channel, credentials and TLS settings.", e);
        }
    }

    /** Puts a message and returns its MQ message id (24 bytes). */
    public byte[] put(String queueName, byte[] body, int ccsid, String format) {
        MQQueue q = null;
        try {
            q = qmgr.accessQueue(queueName, MQConstants.MQOO_OUTPUT | MQConstants.MQOO_FAIL_IF_QUIESCING);
            MQMessage msg = new MQMessage();
            msg.characterSet = ccsid;
            msg.encoding = MQConstants.MQENC_NATIVE;
            msg.format = format;
            msg.write(body);
            MQPutMessageOptions pmo = new MQPutMessageOptions();
            pmo.options = MQConstants.MQPMO_NO_SYNCPOINT | MQConstants.MQPMO_NEW_MSG_ID | MQConstants.MQPMO_FAIL_IF_QUIESCING;
            q.put(msg, pmo);
            LOG.debug("Put {} bytes to {}", body.length, queueName);
            return msg.messageId;
        } catch (MQException | IOException e) {
            throw new IllegalStateException("MQ put to " + queueName + " failed: " + e.getMessage(), e);
        } finally {
            close(q);
        }
    }

    /**
     * Waits up to timeoutMs for a message. If correlationId is not null, only a message with that
     * CorrelId is taken. Returns null if nothing arrives in time.
     */
    public MqResponse get(String queueName, byte[] correlationId, long timeoutMs) {
        MQQueue q = null;
        try {
            q = qmgr.accessQueue(queueName, MQConstants.MQOO_INPUT_AS_Q_DEF | MQConstants.MQOO_FAIL_IF_QUIESCING);
            MQMessage msg = new MQMessage();
            MQGetMessageOptions gmo = new MQGetMessageOptions();
            gmo.options = MQConstants.MQGMO_WAIT | MQConstants.MQGMO_NO_SYNCPOINT | MQConstants.MQGMO_FAIL_IF_QUIESCING;
            gmo.waitInterval = (int) Math.min(Integer.MAX_VALUE, timeoutMs);
            if (correlationId != null) {
                gmo.matchOptions = MQConstants.MQMO_MATCH_CORREL_ID;
                msg.correlationId = correlationId;
            } else {
                gmo.matchOptions = MQConstants.MQMO_NONE;
            }
            q.get(msg, gmo);
            byte[] body = new byte[msg.getDataLength()];
            msg.readFully(body);
            return new MqResponse(body, msg.characterSet, msg.encoding, msg.format.trim(), msg.messageId,
                    msg.correlationId);
        } catch (MQException e) {
            if (e.getReason() == MQConstants.MQRC_NO_MSG_AVAILABLE) {
                return null;
            }
            throw new IllegalStateException("MQ get from " + queueName + " failed (reason " + e.getReason() + ")", e);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read message body from " + queueName, e);
        } finally {
            close(q);
        }
    }

    /** Removes any leftover messages so a test only sees its own output. Returns how many were removed. */
    public int drain(String queueName) {
        int count = 0;
        while (get(queueName, null, 0) != null) {
            count++;
        }
        if (count > 0) LOG.warn("Drained {} leftover message(s) from {}", count, queueName);
        return count;
    }

    private static void close(MQQueue q) {
        if (q != null) {
            try {
                q.close();
            } catch (MQException ignored) {
                // closing a queue handle should not hide the real error
            }
        }
    }

    @Override
    public void close() {
        try {
            qmgr.disconnect();
        } catch (MQException e) {
            LOG.warn("Error disconnecting from queue manager: {}", e.getMessage());
        }
    }

    /** What came back from the output queue, including the MQMD fields we assert on. */
    public record MqResponse(byte[] body, int ccsid, int encoding, String format, byte[] messageId,
                             byte[] correlationId) { }
}
