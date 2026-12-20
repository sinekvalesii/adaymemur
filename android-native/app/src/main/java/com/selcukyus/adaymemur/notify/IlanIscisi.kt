package com.selcukyus.adaymemur.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.selcukyus.adaymemur.BuildConfig
import com.selcukyus.adaymemur.MainActivity
import com.selcukyus.adaymemur.R
import com.selcukyus.adaymemur.data.Bicim
import com.selcukyus.adaymemur.data.Depo
import com.selcukyus.adaymemur.data.IlanlarYanit
import com.selcukyus.adaymemur.data.Takipler
import com.selcukyus.adaymemur.data.json
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Arka planda ilan listesini kontrol eder:
 *  - Pro: profile/takibe uyan yeni ilan çıktığı anda bildirim; başvurusu açılmamış ilanlar açılınca bildirim
 *  - Ücretsiz: her akşam 19:00'dan sonra günün yeni ilanlarının özeti; takip edilen kurumun yeni ilanı anında
 *  - Pro: kaydedilen/başvurulacak ilanlara son başvuru hatırlatması (3 gün kala, son gün)
 */
class IlanIscisi(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        Depo.baslat(applicationContext)
        val ayar = Depo.ayarlar.deger
        if (!ayar.bildirim || !izinVar(applicationContext)) return Result.success()
        val pro = applicationContext.getSharedPreferences("aday_memur_pro", Context.MODE_PRIVATE).getBoolean("pro", false)
        val yanit = runCatching {
            json.decodeFromString(IlanlarYanit.serializer(), Depo.indir("${BuildConfig.DATA_URL}/data/ilanlar.json"))
        }.getOrElse { return Result.retry() }

        val bilinen = Depo.bildirilenler()
        val ids = yanit.ilanlar.map { it.id }.toSet()
        if (bilinen.isEmpty()) { // ilk çalıştırma: mevcut ilanları "görülmüş" say
            Depo.bildirilenKaydet(ids)
            return Result.success()
        }
        val yeniler = yanit.ilanlar.filter { it.id !in bilinen && it.duyuru == null && (Bicim.kalanGun(it.sonBasvuru) ?: 0) >= 0 }

        var hatir = ayar.hatirlatilan
        // Kurum takibi (ücretsiz 1 kurum, Pro sınırsız): kurumun yeni ilanı anında bildirilir.
        // Pro'da kurum eşleşmesi aşağıdaki "ilgili" bildirimine dahil.
        if (!pro && ayar.kurumlar.isNotEmpty()) {
            yeniler.filter { Takipler.kurumEslesir(it, ayar.kurumlar) && "k|${it.id}" !in hatir }.take(3).forEach { i ->
                goster(applicationContext, ("kurum" + i.id).hashCode(), "Takip ettiğin kurumdan yeni ilan", "${i.kurum}: ${i.baslik}", i.id)
                hatir = hatir + "k|${i.id}"
            }
        }
        // Pro: kaydedilen / başvurulacak ilanlar için son başvuru hatırlatması (3 gün kala ve son gün, 09:00 sonrası)
        if (pro && LocalTime.now().hour >= 9) {
            val bitmis = setOf("basvurdum", "sonuc", "kazandim", "olmadi")
            val canli = yanit.ilanlar.associateBy { it.id }
            val adaylar = (Depo.kayitlar.deger.keys + ayar.basvuru.filterValues { it.d == "plan" }.keys)
                .filter { ayar.basvuru[it]?.d !in bitmis }
                .mapNotNull { id -> canli[id] ?: Depo.kayitlar.deger[id]?.ilan }
                .filter { it.duyuru == null }
            adaylar.forEach { i ->
                val k = Bicim.kalanGun(i.sonBasvuru) ?: return@forEach
                val tur = when (k) { 0L -> "SON"; 3L -> "UC"; else -> return@forEach }
                val anahtar = "${i.id}|$tur|${i.sonBasvuru}"
                if (anahtar in hatir) return@forEach
                goster(
                    applicationContext, ("hatir" + anahtar).hashCode(),
                    if (tur == "SON") "⏰ Son gün bugün: ${i.kurum.ifEmpty { i.baslik }}" else "⏰ Son başvuruya 3 gün: ${i.kurum.ifEmpty { i.baslik }}",
                    "${i.baslik} · Son başvuru ${Bicim.uzun(i.sonBasvuru!!)}", i.id,
                )
                hatir = hatir + anahtar
            }
        }
        if (hatir != ayar.hatirlatilan) Depo.ayarlar.guncelle { it.copy(hatirlatilan = hatir.toList().takeLast(600).toSet()) }

        if (pro) {
            val profil = Depo.profil.deger
            val bugun = LocalDate.now().toString()
            val ilgili = yeniler.filter { Takipler.ilgili(it, profil, ayar) }
            var acilis = ayar.acilisTakip
            ilgili.take(5).forEach { i ->
                val kadro = i.kadro?.let { "${Bicim.sayi(it)} kadro · " } ?: ""
                val acilmadi = Takipler.basvuruAcilmadi(i)
                val govde = kadro + when {
                    acilmadi -> "Başvurular ${Bicim.uzun(i.basvuruBaslangic!!)} tarihinde açılıyor; açılınca haber vereceğiz."
                    i.sonBasvuru != null -> "Son başvuru ${Bicim.uzun(i.sonBasvuru)}"
                    else -> i.kurum
                }
                goster(applicationContext, i.id.hashCode(), "Sana uygun yeni ilan: ${i.baslik}", govde, i.id)
                if (acilmadi) acilis = acilis + (i.id to i.basvuruBaslangic!!)
            }
            if (ilgili.size > 5) goster(applicationContext, 7001, "${ilgili.size} yeni ilan sana uygun", "Tümünü görmek için dokun", null)
            // Başvurusu açılan takipli ilanlar
            val acilan = acilis.filter { (_, bas) -> bas <= bugun }
            acilan.keys.forEach { id ->
                val i = yanit.ilanlar.firstOrNull { it.id == id } ?: return@forEach
                goster(applicationContext, ("acilis" + id).hashCode(), "Başvurular açıldı: ${i.baslik}",
                    "${i.kurum}${i.sonBasvuru?.let { " · Son başvuru ${Bicim.uzun(it)}" } ?: ""}", i.id)
            }
            if (acilis != ayar.acilisTakip || acilan.isNotEmpty()) Depo.ayarlar.guncelle { it.copy(acilisTakip = acilis - acilan.keys) }
            Depo.bildirilenKaydet(bilinen + yeniler.map { it.id })
        } else {
            val bugun = LocalDate.now().toString()
            if (LocalTime.now().hour >= 19 && Depo.sonOzet() != bugun) {
                if (yeniler.isNotEmpty()) {
                    val kadro = yeniler.sumOf { it.kadro ?: 0 }
                    goster(
                        applicationContext, 7000, "Bugünün kamu ilanları",
                        "${yeniler.size} yeni ilan" + (if (kadro > 0) ", toplam ${Bicim.sayi(kadro)} kadro" else "") + ". Hemen incele.", null,
                    )
                }
                Depo.sonOzetKaydet(bugun)
                Depo.bildirilenKaydet(bilinen + yeniler.map { it.id })
            }
        }
        com.selcukyus.adaymemur.widget.IlanWidget.guncelle(applicationContext)
        return Result.success()
    }

    companion object {
        const val KANAL = "ilanlar"

        fun kanalOlustur(ctx: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val k = NotificationChannel(KANAL, ctx.getString(R.string.kanal_ilan), NotificationManager.IMPORTANCE_DEFAULT)
            k.description = ctx.getString(R.string.kanal_ilan_aciklama)
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(k)
        }

        fun planla(ctx: Context) {
            val is_ = PeriodicWorkRequestBuilder<IlanIscisi>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("ilan-kontrol", ExistingPeriodicWorkPolicy.UPDATE, is_)
        }

        fun izinVar(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        fun goster(ctx: Context, nid: Int, baslik: String, govde: String, ilanId: String?) {
            if (!izinVar(ctx)) return
            val intent = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                ilanId?.let { putExtra("ilanId", it) }
            }
            val pi = PendingIntent.getActivity(ctx, nid, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(ctx, KANAL)
                .setSmallIcon(R.drawable.ic_bildirim)
                .setColor(0xFFF1D23A.toInt())
                .setContentTitle(baslik.take(110))
                .setContentText(govde)
                .setStyle(NotificationCompat.BigTextStyle().bigText(govde))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            runCatching { NotificationManagerCompat.from(ctx).notify(nid, n) }
        }
    }
}
