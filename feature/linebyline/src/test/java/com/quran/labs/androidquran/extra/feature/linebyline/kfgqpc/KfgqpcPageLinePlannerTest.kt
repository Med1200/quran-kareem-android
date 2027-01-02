package com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.GZIPInputStream

class KfgqpcPageLinePlannerTest {

  private fun resolveAssetsDir(): File {
    val candidates = listOf(
      File("app/src/madani/assets/kfgqpc"),
      File("../app/src/madani/assets/kfgqpc"),
      File("../../app/src/madani/assets/kfgqpc")
    )
    return candidates.first { it.isDirectory }
  }

  private fun loadQdbPages(file: File): Map<Int, List<KfgqpcVerse>> {
    val result = HashMap<Int, MutableList<KfgqpcVerse>>(610)
    DataInputStream(BufferedInputStream(GZIPInputStream(FileInputStream(file)))).use { dis ->
      val count = dis.readUnsignedShort()
      repeat(count) {
        val page = dis.readUnsignedShort()
        val sura = dis.readUnsignedByte()
        val ayah = dis.readUnsignedShort()
        val lineStart = dis.readUnsignedByte()
        val lineEnd = dis.readUnsignedByte()
        val len = dis.readUnsignedShort()
        val bytes = ByteArray(len)
        dis.readFully(bytes)
        val text = String(bytes, Charsets.UTF_8)
        result.getOrPut(page) { ArrayList() }
          .add(KfgqpcVerse(page, sura, ayah, lineStart, lineEnd, text))
      }
    }
    return result
  }

  private fun approxMeasure(token: String): Float {
    val base = token.count { it.code !in 0x064B..0x065F && it.code !in 0x06D6..0x06ED }
    return (base.coerceAtLeast(1) * 28f)
  }

  @Test
  fun page502MatchesExact15LineMadinahMushafStructure() {
    val pages = loadQdbPages(File(resolveAssetsDir(), "hafs.qdb"))
    val p502 = pages.getValue(502)
    val rows = KfgqpcPageLinePlanner.planPage(
      page = 502,
      verses = p502,
      measureTokenWidth = ::approxMeasure,
      spaceWidth = 22f
    )

    assertThat(rows).hasSize(15)

    // Row 6 (index 5) ends Surah Al-Jathiyah at ayah 37
    val row6 = rows[5] as KfgqpcPageRow.VerseTextRow
    assertThat(row6.tokens.last().sura).isEqualTo(45)
    assertThat(row6.tokens.last().ayah).isEqualTo(37)
    assertThat(row6.tokens.last().isAyahMarker).isTrue()

    // Row 7 (index 6) is Surah Al-Ahqaf header; Row 8 (index 7) is Basmalah
    assertThat(rows[6]).isEqualTo(KfgqpcPageRow.SuraHeaderRow(46))
    assertThat(rows[7]).isInstanceOf(KfgqpcPageRow.BasmalahRow::class.java)

    // Row 15 (index 14) ends the page cleanly with Surah Al-Ahqaf ayah 5
    val row15 = rows[14] as KfgqpcPageRow.VerseTextRow
    assertThat(row15.tokens.last().sura).isEqualTo(46)
    assertThat(row15.tokens.last().ayah).isEqualTo(5)
    assertThat(row15.tokens.last().isAyahMarker).isTrue()
  }

  @Test
  fun allEightEditionsProduceExact15LinesAndEndWithAyahAcrossAll604Pages() {
    val assetsDir = resolveAssetsDir()
    val editions = listOf("hafs", "warsh", "qaloon", "shouba", "doori", "soosi", "bazzi", "qumbul")

    for (edition in editions) {
      val pages = loadQdbPages(File(assetsDir, "$edition.qdb"))
      assertThat(pages).hasSize(604)

      for (page in 1..604) {
        val rows = KfgqpcPageLinePlanner.planPage(
          page = page,
          verses = pages.getValue(page),
          measureTokenWidth = ::approxMeasure,
          spaceWidth = 22f
        )
        val expectedRows = if (page <= 2) 8 else 15
        assertThat(rows.size).isEqualTo(expectedRows)

        val lastRow = rows.last() as KfgqpcPageRow.VerseTextRow
        assertThat(lastRow.tokens).isNotEmpty()
        assertThat(lastRow.tokens.last().isAyahMarker).isTrue()

        // Ensure no ayah number marker is detached onto the start of a new line alone
        for (row in rows) {
          if (row is KfgqpcPageRow.VerseTextRow && row.tokens.size > 1) {
            assertThat(row.tokens.first().isAyahMarker).isFalse()
          }
        }
      }
    }
  }

  @Test
  fun page1FatihahMatchesAuthenticMadinahMedallionLines() {
    val pages = loadQdbPages(File(resolveAssetsDir(), "hafs.qdb"))
    val rows = KfgqpcPageLinePlanner.planPage(
      page = 1,
      verses = pages.getValue(1),
      measureTokenWidth = ::approxMeasure,
      spaceWidth = 22f
    )

    assertThat(rows).hasSize(8)
    assertThat(rows[0]).isEqualTo(KfgqpcPageRow.SuraHeaderRow(1))

    val verseLines = rows.drop(1).map { row ->
      val vRow = row as KfgqpcPageRow.VerseTextRow
      assertThat(vRow.isCentered).isTrue()
      vRow.tokens.joinToString(" ") { it.text }
    }

    assertThat(verseLines).containsExactly(
      "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ ١",
      "ٱلۡحَمۡدُ لِلَّهِ رَبِّ ٱلۡعَٰلَمِينَ ٢",
      "ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ ٣ مَٰلِكِ يَوۡمِ ٱلدِّينِ ٤",
      "إِيَّاكَ نَعۡبُدُ وَإِيَّاكَ نَسۡتَعِينُ ٥ ٱهۡدِنَا",
      "ٱلصِّرَٰطَ ٱلۡمُسۡتَقِيمَ ٦ صِرَٰطَ ٱلَّذِينَ أَنۡعَمۡتَ",
      "عَلَيۡهِمۡ غَيۡرِ ٱلۡمَغۡضُوبِ عَلَيۡهِمۡ",
      "وَلَا ٱلضَّآلِّينَ ٧"
    ).inOrder()
  }

  @Test
  fun page2BaqarahMatchesAuthenticMadinahMedallionLines() {
    val pages = loadQdbPages(File(resolveAssetsDir(), "hafs.qdb"))
    val rows = KfgqpcPageLinePlanner.planPage(
      page = 2,
      verses = pages.getValue(2),
      measureTokenWidth = ::approxMeasure,
      spaceWidth = 22f
    )

    assertThat(rows).hasSize(8)
    assertThat(rows[0]).isEqualTo(KfgqpcPageRow.SuraHeaderRow(2))
    assertThat(rows[1]).isInstanceOf(KfgqpcPageRow.BasmalahRow::class.java)

    val lastLine = (rows[7] as KfgqpcPageRow.VerseTextRow).tokens.joinToString(" ") { it.text }
    assertThat(lastLine).isEqualTo("هُمُ ٱلۡمُفۡلِحُونَ ٥")
  }
}
