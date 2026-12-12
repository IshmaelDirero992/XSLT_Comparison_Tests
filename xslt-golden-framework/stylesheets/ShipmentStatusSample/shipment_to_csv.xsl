<?xml version="1.0" encoding="UTF-8"?>
<!-- SAMPLE text stylesheet: shipment events -> CSV with CRLF line endings. -->
<xsl:stylesheet version="1.0"
                xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                xmlns:s="http://example.com/internal/shipment/v1">
    <xsl:output method="text" encoding="UTF-8"/>
    <xsl:param name="runTimestamp" select="''"/>
    <xsl:variable name="crlf" select="'&#13;&#10;'"/>

    <xsl:template match="/s:Shipment">
        <xsl:value-of select="concat('HDR,', s:Id, ',', $runTimestamp, $crlf)"/>
        <xsl:for-each select="s:Events/s:Event">
            <xsl:value-of select="concat('EVT,', position(), ',', s:Code, ',', s:Location, $crlf)"/>
        </xsl:for-each>
        <xsl:value-of select="concat('TRL,', count(s:Events/s:Event), $crlf)"/>
    </xsl:template>
</xsl:stylesheet>
