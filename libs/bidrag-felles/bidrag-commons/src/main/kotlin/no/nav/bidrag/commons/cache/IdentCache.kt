package no.nav.bidrag.commons.cache

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import java.time.Duration

/** Cachen til `IdentConsumer.hentPersonidenter`. */
const val HENT_PERSONIDENTER_CACHE = "bidrag-commons_hentPersonidenter_cache"

/** Cachen til `IdentConsumer.hentAlleIdenter`. */
const val HENT_ALLE_IDENTER_CACHE = "bidrag-commons_hentAlleIdenter_cache"

/** Cachen til `IdentConsumer.sjekkIdent`, som `@SjekkForNyIdent` og `IdentUtils.hentNyesteIdent` bruker. */
const val SJEKK_IDENT_CACHE = "bidrag-commons_sjekkIdent_cache"

/** Cachen til `IdentConsumer.hentGjeldendeIdent`. */
const val HENT_GJELDENDE_IDENT_CACHE = "bidrag-commons_hentGjeldendeIdent_cache"

/** Alle cachene med identer i bidrag-commons. Hver av dem registreres med en egen [identCache]. */
val IDENT_CACHER = listOf(HENT_PERSONIDENTER_CACHE, HENT_ALLE_IDENTER_CACHE, SJEKK_IDENT_CACHE, HENT_GJELDENDE_IDENT_CACHE)

private const val IDENT_CACHE_MAKS_ANTALL = 10_000L
private val IDENT_CACHE_UTLØP = Duration.ofHours(1)

/**
 * Cache for identene til en person, med utløp en time etter lagring og en øvre grense på antall personer.
 * Registreres i appens cache manager under hvert navn i [IDENT_CACHER], med en ny cache for hvert navn. Uten registrering lager
 * `CaffeineCacheManager` cachen uten utløp, og en person som får ny ident beholder de gamle identene i cachen til appen starter på nytt.
 */
fun identCache(): Cache<Any, Any> = Caffeine
    .newBuilder()
    .maximumSize(IDENT_CACHE_MAKS_ANTALL)
    .expireAfterWrite(IDENT_CACHE_UTLØP)
    .build()
