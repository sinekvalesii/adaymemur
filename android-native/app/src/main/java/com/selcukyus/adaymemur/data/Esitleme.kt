package com.selcukyus.adaymemur.data

/**
 * Site ile uygulama arasında üç yönlü birleştirme. [taban] iki tarafın en son aynı olduğu hâldir;
 * böylece bir tarafta silinen ilan öbür taraftan geri gelmez, yeni eklenen de kaybolmaz.
 */
object Esitleme {
    /** Hesapta olması gereken kayıtlı ilan listesi. [bekleyen]: hesapta var, ilan bilgisi bu cihazda yok (silinmiş sayılmaz). */
    fun kayit(bulut: List<String>, yerel: Set<String>, taban: Set<String>?, bekleyen: Set<String>): List<String> {
        if (taban == null) return (bulut + yerel).distinct()
        val silinen = taban - yerel - bekleyen
        val eklenen = yerel - taban
        return (bulut.filter { it !in silinen } + eklenen).distinct()
    }

    fun <T> basvuru(bulut: Map<String, T>, yerel: Map<String, T>, taban: Map<String, T>?): Map<String, T> {
        if (taban == null) return yerel + bulut
        val silinen = taban.keys - yerel.keys
        return bulut.filterKeys { it !in silinen } + yerel.filter { (k, v) -> taban[k] != v }
    }
}
