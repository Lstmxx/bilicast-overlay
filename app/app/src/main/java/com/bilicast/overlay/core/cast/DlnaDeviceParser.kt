package com.bilicast.overlay.core.cast

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URI

object DlnaDeviceParser {
    fun parse(location: String, xml: String): CastDevice? {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(StringReader(xml))
        var friendlyName = ""
        var modelName = ""
        var udn = ""
        var avControl = ""
        var rcControl = ""
        var inService = false
        var serviceType = ""
        var controlUrl = ""
        var event: Int = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val name = p.name
                when (name) {
                    "friendlyName" -> if (friendlyName.isEmpty()) friendlyName = p.nextText().trim()
                    "modelName" -> if (modelName.isEmpty()) modelName = p.nextText().trim()
                    "UDN" -> if (udn.isEmpty()) udn = p.nextText().trim()
                    "service" -> {
                        inService = true
                        serviceType = ""
                        controlUrl = ""
                    }
                    "serviceType" -> if (inService) serviceType = p.nextText().trim()
                    "controlURL" -> if (inService) controlUrl = p.nextText().trim()
                }
            } else if (event == XmlPullParser.END_TAG) {
                if (p.name == "service") {
                    inService = false
                    if (serviceType.contains("AVTransport") && controlUrl.isNotEmpty()) avControl = controlUrl
                    if (serviceType.contains("RenderingControl") && controlUrl.isNotEmpty()) rcControl = controlUrl
                }
            }
            event = p.next()
        }
        if (avControl.isEmpty()) return null
        val base = try {
            URI(location)
        } catch (_: Exception) {
            return null
        }
        val avUrl = base.resolve(avControl).toString()
        val rcUrl = if (rcControl.isNotEmpty()) base.resolve(rcControl).toString() else ""
        val host = base.host ?: ""
        return CastDevice(
            id = udn.ifEmpty { location },
            name = friendlyName.ifEmpty { host },
            host = host,
            location = location,
            controlUrl = avUrl,
            renderingControlUrl = rcUrl,
            model = modelName
        )
    }
}
