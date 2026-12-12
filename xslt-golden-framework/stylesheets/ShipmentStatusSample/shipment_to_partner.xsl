<?xml version="1.0" encoding="UTF-8"?>
<!-- SAMPLE stylesheet: internal shipment status -> partner XML. Replace with the real .xsl from the ACE project. -->
<xsl:stylesheet version="1.0"
                xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                xmlns:s="http://example.com/internal/shipment/v1"
                exclude-result-prefixes="s">
    <xsl:import href="../common/common.xsl"/>
    <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

    <xsl:param name="partnerCode" select="'UNKNOWN'"/>
    <xsl:param name="runTimestamp" select="''"/>

    <xsl:template match="/s:Shipment">
        <PartnerUpdate partner="{$partnerCode}">
            <Header>
                <GeneratedAt><xsl:value-of select="$runTimestamp"/></GeneratedAt>
                <Reference><xsl:value-of select="s:Id"/></Reference>
            </Header>
            <State>
                <xsl:call-template name="map-status">
                    <xsl:with-param name="code" select="s:Status"/>
                </xsl:call-template>
            </State>
            <xsl:if test="s:Consignee">
                <Consignee><xsl:value-of select="s:Consignee"/></Consignee>
            </xsl:if>
            <Events count="{count(s:Events/s:Event)}">
                <xsl:for-each select="s:Events/s:Event">
                    <Event seq="{position()}">
                        <Location><xsl:value-of select="s:Location"/></Location>
                        <Code><xsl:value-of select="s:Code"/></Code>
                    </Event>
                </xsl:for-each>
            </Events>
        </PartnerUpdate>
    </xsl:template>
</xsl:stylesheet>
