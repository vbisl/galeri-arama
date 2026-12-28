package tr.galeriarama

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.galeriarama.data.Half
import tr.galeriarama.index.Resizer
import tr.galeriarama.text.ConceptLexicon
import tr.galeriarama.text.TurkishQueryNormalizer
import tr.galeriarama.text.BpeTokenizer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO
import kotlin.math.abs

/** PC referansları: ml/scripts/make_parity_refs.py */
class ParityTest {
    private val assets = File(System.getProperty("assets")!!)
    private val parity = File(System.getProperty("parity")!!)
    private val lexicon by lazy { ConceptLexicon(File(assets, "concepts.tsv").readText().splitToSequence('\n')) }

    @Test fun tokenizerMatchesHuggingFace() {
        val tok = BpeTokenizer(File(assets, "vocab.txt").readText().splitToSequence('\n'))
        val lines = File(parity, "tokens.tsv").readLines()
        assertTrue(lines.size > 400)
        for (l in lines) { val (t, ids) = l.split('\t'); assertEquals(t, ids, tok.encode(t).joinToString(" ")) }
    }

    @Test fun preprocessingMatchesSiglipProcessor() {
        for (png in parity.listFiles { f -> f.extension == "png" }!!) {
            val im = ImageIO.read(png)
            val got = Resizer.toTensor(im.getRGB(0, 0, im.width, im.height, null, 0, im.width), im.width, im.height)
            val ref = ByteBuffer.wrap(File(parity, png.nameWithoutExtension + ".f32").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            var max = 0f; var sum = 0.0
            for (i in got.indices) { val d = abs(got[i] - ref.get(i)); if (d > max) max = d; sum += d }
            println("${png.name}: en büyük fark $max, ortalama ${sum / got.size}")
            assertTrue("${png.name} $max", max < 0.05f) // 1/255 piksel adımı ≈ 0,015
        }
    }

    @Test fun halfRoundTrip() {
        for (h in 0 until 65536) if ((h shr 10) and 31 != 31) assertEquals(h.toShort(), Half.encode(Half.TABLE[h]))
    }

    private fun names(q: String) = lexicon.match(q).map { m -> m.conceptIds.map { lexicon.concepts[it].name } }

    @Test fun turkishMorphology() {
        for (w in listOf("kedi", "kediler", "kedili", "kedinin", "KEDİLERİ", "kedim")) assertTrue(w, "kedi" in names(w).flatten())
        assertEquals(listOf(listOf("sahil"), listOf("gün batımı")), names("Sahilde gün batımı"))
        assertTrue("köpek" in names("köpeğim").flatten())
        assertTrue("ağaç" in names("ağacın altında").flatten())
        assertTrue("doğum günü pastası" in names("doğum günü pastası").flatten())
        assertFalse("kar" in names("karpuz").flatten())
        assertFalse("at" in names("atkı").flatten())
        assertFalse(TurkishQueryNormalizer.matches("ayna", "ay"))
        assertTrue(TurkishQueryNormalizer.matches("ağaçsız", "ağaç"))
        assertTrue(TurkishQueryNormalizer.matches("arabasını", "araba"))
        assertTrue(TurkishQueryNormalizer.matches("evlerimizden", "ev"))
    }
}
