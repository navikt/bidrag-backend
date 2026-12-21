package no.nav.bidrag.behandling.transformers

import no.nav.bidrag.behandling.fantIkkeRolleISak
import no.nav.bidrag.behandling.service.hentNyesteIdentIgnorerForbidden
import no.nav.bidrag.commons.service.forsendelse.bidragspliktig
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.commons.util.builder
import no.nav.bidrag.domene.enums.rolle.Rolletype
import no.nav.bidrag.domene.ident.KanoniskPersonidentitet
import no.nav.bidrag.domene.ident.Personident
import no.nav.bidrag.transport.sak.BidragssakDto
import no.nav.bidrag.transport.sak.RolleDto

fun BidragssakDto.hentRolleMedFnr(fnr: String): RolleDto = roller.firstOrNull { hentNyesteIdentIgnorerForbidden(it.fødselsnummer?.verdi) == hentNyesteIdentIgnorerForbidden(fnr) }
    ?: fantIkkeRolleISak(saksnummer.verdi, fnr)

val BidragssakDto.barn get() = roller.filter { it.type == Rolletype.BARN }

fun List<BidragssakDto>.filtrerSakerHvorPersonErBP(bp: KanoniskPersonidentitet) = filter { sak ->
    sak.bidragspliktig?.fødselsnummer?.let { it in bp } == true
}

/**
 * Identiteten til personen med alle identene fra bidrag-person.
 * [IdentConsumer] er null bare i enhetstester som lager klassene selv. Da brukes bare den gitte identen.
 */
fun IdentConsumer?.kanoniskPersonidentitet(ident: String): KanoniskPersonidentitet = this?.let { KanoniskPersonidentitet.builder(it).ident(ident).build() }
    ?: KanoniskPersonidentitet.kunGittIdent(Personident(ident))

fun KanoniskPersonidentitet.identverdier(): List<String> = alle.map { it.verdi }
