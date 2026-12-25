package io.github.zell71.shieldiptv.data.guide

import kotlinx.coroutines.runBlocking
import org.xmlpull.mxp1.MXParser

/** A whole guide in memory. The app never holds one; tests are small enough to. */
class ReadGuide(val channels: List<GuideChannel>, val programmes: List<GuideProgramme>)

fun readGuide(xml: String, from: Long, to: Long): ReadGuide = runBlocking {
    val channels = XmltvParser.parseChannels(MXParser(), xml.byteInputStream())
    val named = channels.map { it.id }.toSet().ifEmpty { Regex("channel=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toSet() }
    val programmes = mutableListOf<GuideProgramme>()
    XmltvParser.parseProgrammes(MXParser(), xml.byteInputStream(), from, to, named) { programmes += it }
    ReadGuide(channels, programmes)
}
