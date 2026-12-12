<?xml version="1.0" encoding="UTF-8"?>
<!-- SAMPLE shared templates, pulled in with xsl:import (tests that imports are packaged - N3) -->
<xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">
    <xsl:template name="map-status">
        <xsl:param name="code"/>
        <xsl:choose>
            <xsl:when test="$code = 'DLV'">DELIVERED</xsl:when>
            <xsl:when test="$code = 'OFD'">OUT_FOR_DELIVERY</xsl:when>
            <xsl:when test="$code = 'EXC'">EXCEPTION</xsl:when>
            <xsl:otherwise>IN_TRANSIT</xsl:otherwise>
        </xsl:choose>
    </xsl:template>
</xsl:stylesheet>
