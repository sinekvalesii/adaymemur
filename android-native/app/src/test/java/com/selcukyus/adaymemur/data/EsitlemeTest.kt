package com.selcukyus.adaymemur.data

import org.junit.Assert.assertEquals
import org.junit.Test

class EsitlemeTest {
    @Test fun ilkEsitlemedeIkiTarafBirlesir() =
        assertEquals(listOf("a", "b"), Esitleme.kayit(listOf("a"), setOf("b"), null, emptySet()))

    @Test fun uygulamadaSilinenHesaptanDaSilinir() =
        assertEquals(listOf("b"), Esitleme.kayit(listOf("a", "b"), setOf("b"), setOf("a", "b"), emptySet()))

    @Test fun sitedeSilinenGeriGelmez() =
        assertEquals(listOf("b"), Esitleme.kayit(listOf("b"), setOf("a", "b"), setOf("a", "b"), emptySet()))

    @Test fun ikiTaraftaDaEklenenKalir() =
        assertEquals(listOf("a", "site", "uyg"), Esitleme.kayit(listOf("a", "site"), setOf("a", "uyg"), setOf("a"), emptySet()))

    @Test fun ilanBilgisiInmeyenSilinmisSayilmaz() =
        assertEquals(listOf("a", "eski"), Esitleme.kayit(listOf("a", "eski"), setOf("a"), setOf("a", "eski"), setOf("eski")))

    @Test fun basvuruDurumu() {
        assertEquals(mapOf("x" to "plan"), Esitleme.basvuru(mapOf("x" to "plan"), mapOf("x" to "plan", "y" to "plan"), mapOf("x" to "plan", "y" to "plan")))
        assertEquals(mapOf("x" to "basvurdum"), Esitleme.basvuru(mapOf("x" to "plan"), mapOf("x" to "basvurdum"), mapOf("x" to "plan")))
        assertEquals(emptyMap<String, String>(), Esitleme.basvuru(mapOf("x" to "plan"), emptyMap(), mapOf("x" to "plan")))
    }
}
