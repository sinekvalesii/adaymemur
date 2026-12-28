package com.selcukyus.adaymemur.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.selcukyus.adaymemur.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class Oturum(
    val erisim: String,
    val yenileme: String,
    val bitis: Long,
    val id: String,
    val eposta: String,
    val ad: String = "",
    val soyad: String = "",
    val telefon: String = "",
    val epostaBildirim: Boolean = true,
)

/**
 * Aday Memur hesabı — internet sitesiyle aynı hesap (Supabase Auth).
 * Profil, takipler ve bildirim tercihi buluta yazılır; yeni ilan e-postaları sunucudan gider.
 */
object Hesap {
    private lateinit var prefs: SharedPreferences
    private val kapsam = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _oturum = MutableStateFlow<Oturum?>(null)
    val oturum: StateFlow<Oturum?> = _oturum.asStateFlow()

    private val AUTH get() = "${BuildConfig.SUPABASE_URL}/auth/v1"
    private val REST get() = "${BuildConfig.SUPABASE_URL}/rest/v1"
    const val SIFRE_SAYFASI = "https://adaymemur.com.tr/"

    class Hata(m: String) : Exception(m)

    @Volatile private var ilkGecti = false

    @OptIn(FlowPreview::class)
    fun baslat(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("aday_memur_hesap", Context.MODE_PRIVATE)
        _oturum.value = prefs.getString("oturum", null)?.let { runCatching { json.decodeFromString(Oturum.serializer(), it) }.getOrNull() }
        // Profil veya takipler değişince buluta yaz
        kapsam.launch {
            combine(Depo.profil.akis, Depo.ayarlar.akis, com.selcukyus.adaymemur.billing.Pro.pro) { p, a, pro -> listOf(p, a.takipler, a.acilisTakip.keys, a.bildirim, a.bildirimIlleri, a.kurumlar, a.basvuru, pro) }
                .debounce(1500).collect {
                    com.selcukyus.adaymemur.notify.Cihaz.guncelle(context.applicationContext)
                    if (ilkGecti && _oturum.value != null) runCatching { profilYaz() }
                    ilkGecti = true
                }
        }
        kapsam.launch {
            if (_oturum.value != null) runCatching { profilCek() }
            // Kayıtlı ilanlar siteyle eşitlenir: kayıt değişince ya da ilan listesi yüklenince
            combine(Depo.kayitlar.akis, Depo.ilanlar, _oturum) { k, i, o -> Triple(k.keys, i.size, o?.id) }
                .distinctUntilChanged().debounce(1500).collect { if (it.third != null) runCatching { kayitEsitle() } }
        }
    }

    private fun kaydet(o: Oturum?) {
        _oturum.value = o
        prefs.edit { if (o == null) remove("oturum") else putString("oturum", json.encodeToString(Oturum.serializer(), o)) }
    }

    // ---- HTTP ----
    private fun istek(yontem: String, url: String, govde: JsonElement? = null, token: String? = null, prefer: String? = null): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = yontem; c.connectTimeout = 15000; c.readTimeout = 15000
        c.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
        c.setRequestProperty("Content-Type", "application/json")
        token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
        prefer?.let { c.setRequestProperty("Prefer", it) }
        if (govde != null) { c.doOutput = true; c.outputStream.use { it.write(govde.toString().toByteArray()) } }
        val kod = c.responseCode
        val metin = runCatching { (if (kod < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() }.getOrNull().orEmpty()
        c.disconnect()
        return kod to metin
    }

    private fun hataMetni(govde: String): String {
        val o = runCatching { json.parseToJsonElement(govde).jsonObject }.getOrNull()
        val m = listOf("msg", "error_description", "message", "error").firstNotNullOfOrNull { o?.get(it)?.jsonPrimitive?.content }.orEmpty()
        return when {
            m.contains("Invalid login", true) -> "E-posta veya şifre hatalı."
            m.contains("already registered", true) -> "Bu e-postayla zaten hesap var. Giriş yap."
            m.contains("Password should be", true) -> "Şifre çok zayıf: en az 8 karakter olmalı."
            m.contains("rate limit", true) || m.contains("only request this after", true) -> "Çok sık deneme yapıldı. Birkaç dakika sonra tekrar dene."
            m.contains("invalid", true) && m.contains("email", true) -> "Geçerli bir e-posta adresi yaz."
            m.contains("not confirmed", true) -> "E-posta adresin doğrulanmamış."
            m.isBlank() -> "Bağlantı kurulamadı. İnternetini kontrol et."
            else -> m
        }
    }

    private fun oturumOku(govde: String, ek: Oturum? = null): Oturum {
        val o = json.parseToJsonElement(govde).jsonObject
        val k = o["user"]?.jsonObject ?: throw Hata("Hesap oluşturuldu. Giriş yap.")
        val meta = k["user_metadata"] as? JsonObject
        fun m(a: String) = meta?.get(a)?.jsonPrimitive?.content.orEmpty()
        return Oturum(
            erisim = o["access_token"]?.jsonPrimitive?.content ?: throw Hata("Giriş yapılamadı."),
            yenileme = o["refresh_token"]!!.jsonPrimitive.content,
            bitis = System.currentTimeMillis() / 1000 + (o["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600),
            id = k["id"]!!.jsonPrimitive.content,
            eposta = k["email"]?.jsonPrimitive?.content.orEmpty(),
            ad = ek?.ad ?: m("ad"), soyad = ek?.soyad ?: m("soyad"), telefon = ek?.telefon ?: m("telefon"),
            epostaBildirim = ek?.epostaBildirim ?: true,
        )
    }

    /** Geçerli erişim anahtarı; süresi dolmak üzereyse yeniler. */
    private fun token(): String {
        val o = _oturum.value ?: throw Hata("Oturum yok")
        if (o.bitis - 60 > System.currentTimeMillis() / 1000) return o.erisim
        val (kod, g) = istek("POST", "$AUTH/token?grant_type=refresh_token", buildJsonObject { put("refresh_token", o.yenileme) })
        if (kod !in 200..299) { if (kod in 400..499) kaydet(null); throw Hata("Oturum süresi doldu. Tekrar giriş yap.") }
        val y = oturumOku(g, o)
        kaydet(y)
        return y.erisim
    }

    // ---- Eylemler ----
    suspend fun kayitOl(ad: String, soyad: String, telefon: String, eposta: String, sifre: String) = withContext(Dispatchers.IO) {
        val (kod, g) = istek("POST", "$AUTH/signup", buildJsonObject {
            put("email", eposta.trim()); put("password", sifre)
            put("data", buildJsonObject { put("ad", ad.trim()); put("soyad", soyad.trim()); put("telefon", telefon) })
        })
        if (kod !in 200..299) throw Hata(hataMetni(g))
        val o = runCatching { json.parseToJsonElement(g).jsonObject }.getOrNull()
        if (o?.get("access_token") == null) throw Hata("Hesabın oluşturuldu. E-postana gelen bağlantıyı onayla, sonra giriş yap.")
        kaydet(oturumOku(g))
        profilOlustur()
    }

    suspend fun girisYap(eposta: String, sifre: String) = withContext(Dispatchers.IO) {
        val (kod, g) = istek("POST", "$AUTH/token?grant_type=password", buildJsonObject { put("email", eposta.trim()); put("password", sifre) })
        if (kod !in 200..299) throw Hata(hataMetni(g))
        kaydet(oturumOku(g))
        if (!profilCek()) profilOlustur()
    }

    suspend fun sifreSifirla(eposta: String) = withContext(Dispatchers.IO) {
        val hedef = java.net.URLEncoder.encode(SIFRE_SAYFASI, "UTF-8")
        val (kod, g) = istek("POST", "$AUTH/recover?redirect_to=$hedef", buildJsonObject { put("email", eposta.trim()) })
        if (kod !in 200..299) throw Hata(hataMetni(g))
    }

    suspend fun cikisYap() = withContext(Dispatchers.IO) {
        runCatching { istek("POST", "$AUTH/logout", token = token()) }
        kaydet(null); esitlemeSifirla()
    }

    /** Hesabı ve tüm verilerini kalıcı olarak siler (sunucuda hesap_sil fonksiyonu). */
    suspend fun hesabiSil() = withContext(Dispatchers.IO) {
        val (kod, g) = istek("POST", "$REST/rpc/hesap_sil", buildJsonObject { }, token = token())
        if (kod !in 200..299) throw Hata(hataMetni(g))
        kaydet(null); esitlemeSifirla()
    }

    suspend fun bilgileriGuncelle(ad: String, soyad: String, telefon: String) = withContext(Dispatchers.IO) {
        val o = _oturum.value ?: return@withContext
        satirGuncelle(buildJsonObject { put("ad", ad); put("soyad", soyad); put("telefon", telefon) })
        kaydet(o.copy(ad = ad, soyad = soyad, telefon = telefon))
    }

    suspend fun epostaBildirimi(acik: Boolean) = withContext(Dispatchers.IO) {
        val o = _oturum.value ?: return@withContext
        satirGuncelle(buildJsonObject { put("bildirim", acik) })
        kaydet(o.copy(epostaBildirim = acik))
    }

    private fun satirGuncelle(alan: JsonObject) {
        val o = _oturum.value ?: return
        val g = JsonObject(alan + ("guncelleme" to JsonPrimitive(java.time.Instant.now().toString())))
        val (kod, m) = istek("PATCH", "$REST/profiller?id=eq.${o.id}", g, token(), "return=minimal")
        if (kod !in 200..299) throw Hata(hataMetni(m))
    }

    // ---- Profil eşitleme ----
    private fun profilJson(): JsonObject {
        val p = Depo.profil.deger; val a = Depo.ayarlar.deger
        return buildJsonObject {
            put("kaynak", "android")
            p.egitim?.let { put("egitim", it) } ?: put("egitim", "")
            put("bolum", p.bolum)
            put("puanlar", buildJsonObject { p.puanlar.forEach { (k, v) -> put(k, v) } })
            put("iller", buildJsonArray { p.iller.forEach { add(JsonPrimitive(it)) } })
            put("takip", buildJsonArray {
                a.takipler.forEach { t ->
                    add(buildJsonObject {
                        put("id", t.id)
                        put("unvanlar", buildJsonArray { t.unvanlar.forEach { add(JsonPrimitive(it)) } })
                        put("kurum", t.kurum); put("profilIlleri", t.profilIlleri)
                    })
                }
            })
            put("acilis", buildJsonArray { a.acilisTakip.keys.forEach { add(JsonPrimitive(it)) } })
            p.dogumYili?.let { put("dogumYili", it) }
            p.kpssYili?.let { put("kpssYili", it) }
            put("ehliyet", buildJsonArray { p.ehliyet.forEach { add(JsonPrimitive(it)) } })
            put("sertifikalar", p.sertifikalar)
            put("kurumlar", buildJsonArray { a.kurumlar.forEach { add(JsonPrimitive(it)) } })
            put("basvuru", buildJsonObject { a.basvuru.forEach { (id, b) -> put(id, buildJsonObject { put("d", b.d); put("t", b.t) }) } })
        }
    }

    private fun profilOlustur() {
        val o = _oturum.value ?: return
        val g = buildJsonObject {
            put("id", o.id); put("ad", o.ad); put("soyad", o.soyad); put("telefon", o.telefon); put("eposta", o.eposta)
            put("profil", profilJson())
        }
        istek("POST", "$REST/profiller", g, token(), "resolution=merge-duplicates,return=minimal")
    }

    fun profilYaz() {
        if (_oturum.value == null) return
        val gonderilen = Depo.ayarlar.deger.basvuru
        satirGuncelle(buildJsonObject { put("profil", profilJson()) })
        Depo.ayarlar.guncelle { it.copy(basvuruTaban = gonderilen) }
    }

    private val kayitKilidi = Any()

    /** Kayıtlı ilanları hesapla (ve dolayısıyla internet sitesiyle) iki yönlü eşitler. */
    fun kayitEsitle() = synchronized(kayitKilidi) {
        val o = _oturum.value ?: return
        val (kod, g) = istek("GET", "$REST/profiller?id=eq.${o.id}&select=kayit", token = token())
        if (kod !in 200..299) return
        val satir = runCatching { json.parseToJsonElement(g).jsonArray.firstOrNull()?.jsonObject }.getOrNull() ?: return
        val bulut = (satir["kayit"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()
        val a = Depo.ayarlar.deger
        val yerel = Depo.kayitlar.deger.keys.toSet()
        val sonuc = Esitleme.kayit(bulut, yerel, a.kayitTaban, a.kayitBekleyen)
        if (sonuc != bulut) satirGuncelle(buildJsonObject { put("kayit", buildJsonArray { sonuc.forEach { add(JsonPrimitive(it)) } }) })
        val yeni = (sonuc - yerel).mapNotNull { id -> Depo.ilan(id) }
        val silinecek = yerel - sonuc.toSet()
        // Önce taban yazılır: aşağıdaki yerel değişiklik yeniden "eklendi/silindi" sayılmasın
        Depo.ayarlar.guncelle { it.copy(kayitTaban = sonuc.toSet(), kayitBekleyen = (sonuc - yerel - yeni.map { i -> i.id }.toSet()).toSet()) }
        if (yeni.isNotEmpty() || silinecek.isNotEmpty())
            Depo.kayitlar.guncelle { k -> k - silinecek + yeni.associate { it.id to Kayit(it, System.currentTimeMillis()) } }
    }

    /** Hesaptan çıkınca eşitleme geçmişi sıfırlanır; başka hesapla girilirse silme bilgisi ona taşınmaz. */
    private fun esitlemeSifirla() = Depo.ayarlar.guncelle { it.copy(kayitTaban = null, kayitBekleyen = emptySet(), basvuruTaban = null) }

    /** Buluttaki profili cihaza alır. Satır yoksa false. */
    fun profilCek(): Boolean {
        val o = _oturum.value ?: return false
        val (kod, g) = istek("GET", "$REST/profiller?id=eq.${o.id}&select=ad,soyad,telefon,bildirim,profil", token = token())
        if (kod !in 200..299) return false
        val satir = runCatching { json.parseToJsonElement(g).jsonArray.firstOrNull()?.jsonObject }.getOrNull() ?: return false
        fun s(a: String) = satir[a]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content.orEmpty()
        kaydet(o.copy(ad = s("ad"), soyad = s("soyad"), telefon = s("telefon"), epostaBildirim = satir["bildirim"]?.jsonPrimitive?.booleanOrNull ?: true))
        val p = satir["profil"] as? JsonObject ?: return true
        val egitim = p["egitim"]?.jsonPrimitive?.content?.ifBlank { null }
        val puanlar = (p["puanlar"] as? JsonObject)?.mapNotNull { (k, v) -> v.jsonPrimitive.doubleOrNull?.let { k to it } }?.toMap().orEmpty()
        val iller = (p["iller"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()
        val bolum = p["bolum"]?.jsonPrimitive?.content.orEmpty()
        val dyil = p["dogumYili"]?.jsonPrimitive?.content?.toIntOrNull()
        val kyil = p["kpssYili"]?.jsonPrimitive?.content?.toIntOrNull()
        val ehl = (p["ehliyet"] as? JsonArray)?.map { it.jsonPrimitive.content }
        val ser = p["sertifikalar"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
        Depo.profil.guncelle { it.copy(dogumYili = dyil ?: it.dogumYili, kpssYili = kyil ?: it.kpssYili, ehliyet = ehl ?: it.ehliyet, sertifikalar = ser ?: it.sertifikalar) }
        val kurumlar = (p["kurumlar"] as? JsonArray)?.map { it.jsonPrimitive.content }
        val basvuru = (p["basvuru"] as? JsonObject)?.mapNotNull { (id, v) ->
            val o = v as? JsonObject ?: return@mapNotNull null
            val d = o["d"]?.jsonPrimitive?.content ?: return@mapNotNull null
            id to BasvuruDurumu(d, o["t"]?.jsonPrimitive?.content.orEmpty())
        }?.toMap()
        Depo.ayarlar.guncelle { a -> a.copy(kurumlar = kurumlar ?: a.kurumlar, 
            // Hesapta alan hiç yoksa (eski sürüm yazmış olabilir) cihazdaki durumlar korunur
            basvuru = if (basvuru != null) Esitleme.basvuru(basvuru, a.basvuru, a.basvuruTaban) else a.basvuru,
            basvuruTaban = basvuru ?: a.basvuruTaban) }
        if (egitim != null || puanlar.isNotEmpty() || iller.isNotEmpty()) {
            Depo.profil.guncelle { it.copy(egitim = egitim ?: it.egitim, bolum = bolum.ifBlank { it.bolum }, puanlar = puanlar.ifEmpty { it.puanlar }, iller = iller, tamamlandi = true) }
        }
        val takip = (p["takip"] as? JsonArray)?.mapNotNull { e ->
            val t = e as? JsonObject ?: return@mapNotNull null
            Takip(
                id = t["id"]?.jsonPrimitive?.content ?: java.util.UUID.randomUUID().toString(),
                unvanlar = (t["unvanlar"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty(),
                kurum = t["kurum"]?.jsonPrimitive?.content.orEmpty(),
                profilIlleri = t["profilIlleri"]?.jsonPrimitive?.booleanOrNull ?: true,
            )
        }.orEmpty()
        val acilis = (p["acilis"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()
        Depo.ayarlar.guncelle { a ->
            a.copy(
                takipler = (a.takipler + takip).distinctBy { it.id },
                acilisTakip = a.acilisTakip + acilis.filter { it !in a.acilisTakip }.associateWith { id -> Depo.ilanlar.value.find { it.id == id }?.basvuruBaslangic.orEmpty() },
            )
        }
        return true
    }
}
