package com.selcukyus.adaymemur

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.selcukyus.adaymemur.data.Depo
import com.selcukyus.adaymemur.data.Hesap
import com.selcukyus.adaymemur.data.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** Canlı sistemde geçici bir hesapla site ↔ uygulama eşitlemesi. Hesap test sonunda silinir. */
@RunWith(AndroidJUnit4::class)
class CanliEsitlemeTest {
    private fun adim(s: String) = Log.i("AMTEST", "TAMAM $s")

    /** Sitenin yaptığı gibi hesabın satırını okur/yazar. */
    private fun site(govde: JsonObject? = null): JsonObject {
        val o = Hesap.oturum.value!!
        val c = URL("${BuildConfig.SUPABASE_URL}/rest/v1/profiller?id=eq.${o.id}&select=kayit,profil").openConnection() as HttpURLConnection
        c.requestMethod = if (govde == null) "GET" else "PATCH"
        c.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
        c.setRequestProperty("Authorization", "Bearer ${o.erisim}")
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Prefer", "return=representation")
        if (govde != null) { c.doOutput = true; c.outputStream.use { it.write(govde.toString().toByteArray()) } }
        assertTrue("sunucu ${c.responseCode}", c.responseCode in 200..299)
        return json.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonArray.first().jsonObject
    }
    private fun siteKayit() = (site()["kayit"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty().toSet()
    private fun siteKayitYaz(ids: List<String>) { site(buildJsonObject { put("kayit", JsonArray(ids.map { JsonPrimitive(it) })) }) }
    private fun siteBasvuru(id: String) = site()["profil"]?.jsonObject?.get("basvuru")?.jsonObject?.get(id)?.jsonObject?.get("d")?.jsonPrimitive?.content
    private fun yerel() = Depo.kayitlar.deger.keys.toSet()

    private fun bekle(ne: String, kosul: () -> Boolean) {
        repeat(20) { if (kosul()) return; Thread.sleep(1000) }
        throw AssertionError("Zaman aşımı: $ne")
    }

    @Test fun esitleme() = runBlocking<Unit> {
        val eposta = "selcukyuss+amtest${System.currentTimeMillis()}@gmail.com"
        val sifre = UUID.randomUUID().toString()
        Depo.yenile()
        val (a, b) = Depo.ilanlar.value.take(2).also { assertEquals(2, it.size) }
        adim("ilanlar indi: ${Depo.ilanlar.value.size}")
        Hesap.kayitOl("Test", "Hesabı", "", eposta, sifre)
        try {
            assertNotNull(Hesap.oturum.value)
            Hesap.epostaBildirimi(false)
            adim("kayıt ve giriş (telefonsuz)")

            assertEquals(true, Depo.kaydetDegistir(a, false))
            bekle("uygulamada kaydedilen ilan sitede") { siteKayit() == setOf(a.id) }
            adim("uygulamada kaydet -> sitede göründü")

            siteKayitYaz(listOf(a.id, b.id)); Hesap.kayitEsitle()
            assertEquals(setOf(a.id, b.id), yerel())
            adim("sitede kaydet -> uygulamada göründü")

            Depo.kaydetDegistir(a, false)
            bekle("uygulamada silinen ilan sitede de silinir") { siteKayit() == setOf(b.id) }
            Hesap.kayitEsitle(); assertEquals(setOf(b.id), yerel())
            adim("uygulamada sil -> siteden silindi, geri gelmedi")

            siteKayitYaz(emptyList()); Hesap.kayitEsitle()
            assertEquals(emptySet<String>(), yerel())
            adim("sitede sil -> uygulamadan silindi")

            Depo.basvuruYaz(a, "plan")
            bekle("başvuru durumu sitede") { siteBasvuru(a.id) == "plan" }
            val p = site()["profil"]!!.jsonObject
            site(buildJsonObject { put("profil", JsonObject(p + ("basvuru" to buildJsonObject { put(a.id, buildJsonObject { put("d", "basvurdum"); put("t", "2027-01-02") }) }))) })
            Hesap.profilCek()
            assertEquals("basvurdum", Depo.basvuruDurumu(a.id))
            adim("başvuru durumu iki yönde eşitlendi")

            if (a.id !in yerel()) Depo.kaydetDegistir(a, false)
            bekle("çıkış öncesi kayıt sitede") { a.id in siteKayit() }
            val once = siteKayit()
            Hesap.cikisYap()
            Depo.kayitlar.guncelle { emptyMap() }
            Hesap.girisYap(eposta, sifre); Hesap.kayitEsitle()
            assertEquals(once, yerel()); assertEquals(once, siteKayit())
            adim("çıkış + yeni cihazda giriş -> kayıtlar korundu")
        } finally {
            if (Hesap.oturum.value == null) Hesap.girisYap(eposta, sifre)
            Hesap.hesabiSil()
            adim("test hesabı silindi")
        }
        assertTrue("silinen hesapla girilememeli", runCatching { Hesap.girisYap(eposta, sifre) }.isFailure)
        adim("silinen hesapla giriş reddedildi")
    }
}
