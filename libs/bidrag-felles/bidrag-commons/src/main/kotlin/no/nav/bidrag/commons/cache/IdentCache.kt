package no.nav.bidrag.commons.cache

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine

/** Cachen til `IdentConsumer.hentPersonidenter`. */
const val HENT_PERSONIDENTER_CACHE = "bidrag-commons_hentPersonidenter_cache"

private const val IDENT_CACHE_MAKS_ANTALL = 10_000L

/**
 * Cache for identene til en person, med utløp før starten av neste arbeidsdag og en øvre grense på antall personer.
 * Registreres i appens cache manager under [HENT_PERSONIDENTER_CACHE]. Uten registrering lager `CaffeineCacheManager` cachen
 * uten utløp, og en person som får ny ident beholder de gamle identene i cachen til appen starter på nytt.
 */
fun identCache(): Cache<Any, Any> = Caffeine
    .newBuilder()
    .maximumSize(IDENT_CACHE_MAKS_ANTALL)
    .expireAfter(InvaliderCacheFørStartenAvArbeidsdag())
    .build()
