package com.selcukyus.adaymemur.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.selcukyus.adaymemur.billing.Pro
import com.selcukyus.adaymemur.data.Bicim
import com.selcukyus.adaymemur.data.Depo
import com.selcukyus.adaymemur.data.Ilan
import com.selcukyus.adaymemur.data.Sabitler
import com.selcukyus.adaymemur.ui.components.AltBaslik
import com.selcukyus.adaymemur.ui.components.Buton
import com.selcukyus.adaymemur.ui.components.ButonTur
import com.selcukyus.adaymemur.ui.components.Cip
import com.selcukyus.adaymemur.ui.components.Kart
import com.selcukyus.adaymemur.ui.components.Rozet
import com.selcukyus.adaymemur.ui.components.RozetTon
import com.selcukyus.adaymemur.ui.components.Yazi
import com.selcukyus.adaymemur.ui.theme.T

fun durumTonu(d: String?) = when (d) {
    "kazandim" -> RozetTon.OK
    "olmadi" -> RozetTon.BAD
    "basvurdum", "sonuc" -> RozetTon.FORM
    "plan" -> RozetTon.WARN
    else -> RozetTon.MUTE
}

/** İlan detayındaki başvuru araçları: durum, kurum takibi, karşılaştırma, hazırlık listesi. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BasvuruAraclari(ilan: Ilan, pro: Boolean, metinYuklendi: Boolean, git: Gezgin, bildir: (String) -> Unit) {
    val p = T.p
    val ayar by Depo.ayarlar.akis.collectAsState()
    var belgeler by remember(ilan.id) { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(ilan.id, metinYuklendi) { if (metinYuklendi) belgeler = Depo.belgeler(ilan) }
    val durum = ayar.basvuru[ilan.id]?.d

    Yazi("Başvuru durumum", Modifier.padding(top = 24.dp, bottom = 8.dp), boyut = 16, agirlik = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Sabitler.DURUM_ADI.forEach { (k, ad) ->
            Cip(ad, durum == k, kucuk = true) {
                val yeni = if (durum == k) null else k
                Depo.basvuruYaz(ilan, yeni)
                if (yeni != null) bildir("Başvuru panelinde: $ad")
                if (yeni == "basvurdum" || yeni == "kazandim") com.selcukyus.adaymemur.review.Degerlendirme.olumlu()
            }
        }
    }

    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ilan.kurum.isNotBlank()) {
            val takipte = ilan.kurum in ayar.kurumlar
            Buton(if (takipte) "Kurum takipte" else "Kurumu takip et", {
                when (Depo.kurumDegistir(ilan.kurum, pro)) {
                    true -> bildir("${ilan.kurum} yeni ilan yayımlayınca haber vereceğiz")
                    false -> bildir("Kurum takibi bırakıldı")
                    null -> { bildir("Ücretsiz planda ${Sabitler.UCRETSIZ_KURUM} kurum takip edebilirsin"); git.pro() }
                }
            }, Modifier.weight(1f), tur = if (takipte) ButonTur.IKINCIL else ButonTur.ANA, ikon = if (takipte) Icons.Default.Check else Icons.Outlined.AccountBalance)
        }
        val karsta = ilan.id in ayar.karsilastir
        Buton(if (karsta) "Karşılaştırmada" else "Karşılaştır", {
            when (Depo.karsDegistir(ilan.id, pro)) {
                true -> if (Depo.ayarlar.deger.karsilastir.size >= 2) git.karsilastir() else bildir("Karşılaştırmak için bir ilan daha ekle")
                false -> bildir("Karşılaştırmadan çıkarıldı")
                null -> {
                    if (pro) bildir("En fazla ${Sabitler.PRO_KARSILASTIR} ilan karşılaştırılabilir")
                    else { bildir("Ücretsiz planda ${Sabitler.UCRETSIZ_KARSILASTIR} ilan; Pro ile ${Sabitler.PRO_KARSILASTIR}"); git.pro() }
                }
            }
        }, Modifier.weight(1f), tur = ButonTur.IKINCIL, ikon = if (karsta) Icons.Default.Check else Icons.Outlined.CompareArrows)
    }

    if (belgeler.isNotEmpty()) {
        val isaretli = ayar.hazirlik[ilan.id].orEmpty()
        Yazi("Başvuru hazırlık listesi", Modifier.padding(top = 24.dp, bottom = 4.dp), boyut = 16, agirlik = FontWeight.Bold)
        Yazi("İlan metninden çıkarılan istenen belgeler · ${isaretli.size}/${belgeler.size} hazır", Modifier.padding(bottom = 8.dp), boyut = 13, renk = p.ink3)
        Kart(Modifier.fillMaxWidth()) {
            belgeler.forEachIndexed { n, b ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { Depo.hazirlikDegistir(ilan.id, n) }.padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(if (n in isaretli) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, null, Modifier.size(20.dp), tint = if (n in isaretli) p.ok else p.ink3)
                    Yazi(b, boyut = 14, renk = if (n in isaretli) p.ink3 else p.ink)
                }
            }
        }
    }
}

/** Son başvuru tarihlerini .ics takvim dosyası olarak üretir (alarmlar: 3 gün önce ve aynı gün). */
fun icsMetni(liste: List<Ilan>): String {
    fun kac(s: String) = s.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", " ")
    val sb = StringBuilder("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Aday Memur//TR\r\nCALSCALE:GREGORIAN\r\n")
    liste.filter { it.sonBasvuru != null }.forEach { i ->
        val g = Bicim.gun(i.sonBasvuru!!) ?: return@forEach
        val f = java.time.format.DateTimeFormatter.BASIC_ISO_DATE
        sb.append("BEGIN:VEVENT\r\nUID:${i.id}@adaymemur.com.tr\r\nDTSTAMP:${java.time.LocalDate.now().format(f)}T000000Z\r\n")
            .append("DTSTART;VALUE=DATE:${g.format(f)}\r\nDTEND;VALUE=DATE:${g.plusDays(1).format(f)}\r\n")
            .append("SUMMARY:${kac("Son başvuru: " + i.kurum.ifEmpty { i.baslik })}\r\n")
            .append("DESCRIPTION:${kac(i.baslik + " — " + i.url)}\r\nURL:${i.url}\r\n")
            .append("BEGIN:VALARM\r\nTRIGGER:-P3D\r\nACTION:DISPLAY\r\nDESCRIPTION:Son başvuruya 3 gün\r\nEND:VALARM\r\n")
            .append("BEGIN:VALARM\r\nTRIGGER:PT9H\r\nACTION:DISPLAY\r\nDESCRIPTION:Bugün son gün\r\nEND:VALARM\r\nEND:VEVENT\r\n")
    }
    return sb.append("END:VCALENDAR\r\n").toString()
}

private fun dosyayaYaz(ctx: Context, uri: Uri, metin: String) =
    runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(metin.toByteArray()) } != null }.getOrDefault(false)

/** Başvuru panelinin üst bölümü: durum özetleri, kurum takibi, karşılaştırma, takvim dışa aktarımı. */
@Composable
fun PanelUstu(hepsi: List<Ilan>, pro: Boolean, filtre: String?, filtreSec: (String?) -> Unit, git: Gezgin, bildir: (String) -> Unit) {
    val p = T.p
    val ctx = LocalContext.current
    val ayar by Depo.ayarlar.akis.collectAsState()
    val ilanlar by Depo.ilanlar.collectAsState()
    val aktif = hepsi.filter { (Bicim.kalanGun(it.sonBasvuru) ?: -1) >= 0 && ayar.basvuru[it.id]?.d !in setOf("basvurdum", "sonuc", "kazandim", "olmadi") }
    val kaydet = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        if (uri != null) bildir(if (dosyayaYaz(ctx, uri, icsMetni(aktif))) "${aktif.size} son başvuru takvim dosyasına yazıldı" else "Dosya kaydedilemedi")
    }

    Column(Modifier.padding(horizontal = 16.dp)) {
        // Durum filtresi
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Cip("Tümü · ${hepsi.size}", filtre == null, kucuk = true) { filtreSec(null) }
            Sabitler.DURUM_ADI.forEach { (k, ad) ->
                val n = hepsi.count { ayar.basvuru[it.id]?.d == k }
                if (n > 0) Cip("$ad · $n", filtre == k, kucuk = true) { filtreSec(if (filtre == k) null else k) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Buton("Karşılaştır (${ayar.karsilastir.size})", git::karsilastir, Modifier.weight(1f), tur = ButonTur.IKINCIL, ikon = Icons.Outlined.CompareArrows, pasif = ayar.karsilastir.size < 2)
            Buton("Takvime aktar", {
                if (!pro) { bildir("Tüm son başvuruları tek dosyada takvime aktarmak Pro özelliğidir"); git.pro() }
                else if (aktif.none { it.sonBasvuru != null }) bildir("Takvime aktarılacak açık başvuru yok")
                else kaydet.launch("aday-memur-basvurular.ics")
            }, Modifier.weight(1f), tur = ButonTur.IKINCIL, ikon = if (pro) Icons.Outlined.CalendarMonth else Icons.Default.Lock)
        }

        Kart(Modifier.padding(top = 12.dp).fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Yazi("Takip ettiğim kurumlar", Modifier.weight(1f), agirlik = FontWeight.Bold)
                Yazi(if (pro) "${ayar.kurumlar.size}" else "${ayar.kurumlar.size}/${Sabitler.UCRETSIZ_KURUM}", boyut = 13, renk = p.ink3)
            }
            if (ayar.kurumlar.isEmpty()) {
                Yazi("İlan detayında “Kurumu takip et”e dokun; kurum yeni ilan yayımlayınca bildirim alırsın.", Modifier.padding(top = 6.dp), boyut = 14, renk = p.ink2)
            }
            ayar.kurumlar.forEach { k ->
                val n = ilanlar.count { i -> (Bicim.kalanGun(i.sonBasvuru) ?: 0) >= 0 && i.duyuru == null && Bicim.katla(i.kurum).contains(Bicim.katla(k)) }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Yazi(k, boyut = 14, agirlik = FontWeight.SemiBold, satir = 2)
                        Yazi("$n açık ilan", boyut = 12, renk = p.ink3)
                    }
                    IconButton(onClick = { Depo.kurumDegistir(k, pro) }) { Icon(Icons.Default.Close, "Kaldır", tint = p.ink3) }
                }
            }
            if (!pro) {
                Yazi("Pro ile sınırsız kurum takibi, 3 ilan karşılaştırma, son başvuru hatırlatmaları ve toplu takvim aktarımı.", Modifier.padding(top = 10.dp).clickable(onClick = git::pro), boyut = 13, agirlik = FontWeight.SemiBold, renk = p.formInk)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Seçilen ilanları yan yana karşılaştırır (ücretsiz 2, Pro 3). */
@Composable
fun KarsilastirEkrani(git: Gezgin) {
    val p = T.p
    val ayar by Depo.ayarlar.akis.collectAsState()
    val ilanlar by Depo.ilanlar.collectAsState()
    val kayitlar by Depo.kayitlar.akis.collectAsState()
    val liste = ayar.karsilastir.mapNotNull { id -> ilanlar.firstOrNull { it.id == id } ?: kayitlar[id]?.ilan }
    val satirlar: List<Pair<String, (Ilan) -> String>> = listOf(
        "Kurum" to { i -> i.kurum.ifEmpty { "—" } },
        "Tür" to { i -> Sabitler.TUR_ADI[i.tur] ?: "Diğer" },
        "Kadro" to { i -> i.kadro?.let { Bicim.sayi(it) } ?: "—" },
        "Son başvuru" to { i -> i.sonBasvuru?.let { Bicim.uzun(it) + " · " + Bicim.kalanMetin(it).first } ?: "İlan metninde" },
        "Öğrenim" to { i -> i.egitim.joinToString(", ") { Sabitler.EGITIM_ADI[it] ?: it }.ifEmpty { "—" } },
        "KPSS" to { i -> when { i.kpssGerekli == false -> "Şart yok"; i.kpss.isNotEmpty() -> i.kpss.joinToString(", ") { k -> k.tur + (k.min?.let { " ≥ $it" } ?: "") }; else -> "İlan metninde" } },
        "KPSS yılı" to { i -> i.kpssYil.joinToString(", ").ifEmpty { "—" } },
        "Yaş sınırı" to { i -> i.yasUst?.let { "$it yaşından küçük" } ?: "—" },
        "Sürücü belgesi" to { i -> i.ehliyet.joinToString(", ").ifEmpty { "—" } },
        "Kadro yeri" to { i -> i.iller.joinToString(", ") { Sabitler.ILLER[it] ?: it }.ifEmpty { "Türkiye geneli" } },
        "Durumum" to { i -> ayar.basvuru[i.id]?.d?.let { Sabitler.DURUM_ADI[it] } ?: "—" },
    )
    Column(Modifier.fillMaxSize().background(p.paper)) {
        AltBaslik("İlan karşılaştırma", git::geri)
        if (liste.size < 2) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Yazi("Karşılaştırmak için en az 2 ilan seç", boyut = 18, agirlik = FontWeight.Bold)
                Yazi("İlan detayında “Karşılaştır”a dokun. Ücretsiz planda 2, Pro ile 3 ilan yan yana görülür.", renk = p.ink2)
                Buton("İlanlara göz at", git::ilanlarSekmesi, Modifier.fillMaxWidth(), tur = ButonTur.IKINCIL)
            }
            return
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(16.dp)) {
            val gen = 170.dp
            Row {
                Spacer(Modifier.width(110.dp))
                liste.forEach { i ->
                    Column(Modifier.width(gen).padding(end = 10.dp)) {
                        Yazi(i.baslik, Modifier.clickable { git.ilan(i.id) }, boyut = 14, agirlik = FontWeight.Bold, satir = 4)
                        Yazi("Çıkar", Modifier.padding(top = 4.dp).clickable { Depo.karsDegistir(i.id, true) }, boyut = 12, agirlik = FontWeight.SemiBold, renk = p.bad)
                    }
                }
            }
            satirlar.forEachIndexed { n, (ad, f) ->
                Row(Modifier.padding(top = 8.dp).background(if (n % 2 == 0) p.sheet else p.paper).padding(vertical = 8.dp)) {
                    Yazi(ad, Modifier.width(110.dp).padding(start = 6.dp), boyut = 12, agirlik = FontWeight.SemiBold, renk = p.ink3)
                    liste.forEach { i -> Box(Modifier.width(gen).padding(end = 10.dp)) { Yazi(f(i), boyut = 13) } }
                }
            }
            Yazi("Otomatik çıkarımdır; kesin şartlar için resmî ilan metnini esas al.", Modifier.padding(top = 16.dp), boyut = 12, renk = p.ink3)
        }
    }
}

@Composable
fun DurumRozeti(id: String) {
    val ayar by Depo.ayarlar.akis.collectAsState()
    val d = ayar.basvuru[id]?.d ?: return
    Rozet(Sabitler.DURUM_ADI[d] ?: d, durumTonu(d))
}
