package no.nav.bidrag.automatiskjobb.service

import no.nav.bidrag.automatiskjobb.domene.Endringsmelding
import no.nav.bidrag.automatiskjobb.persistence.repository.BarnRepository
import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.commons.util.builder
import no.nav.bidrag.commons.util.secureLogger
import no.nav.bidrag.domene.ident.KanoniskPersonidentitet
import no.nav.bidrag.domene.ident.Personident
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class PersonHendelseService(
    private val barnRepository: BarnRepository,
    private val identConsumer: IdentConsumer,
) {
    @Transactional
    fun behandlePersonHendelse(hendelse: Endringsmelding) {
        val barnSomKravhaver = hendelse.personidenter.associateWith { barnRepository.findAllByKravhaver(it) }
        val barnSomSkyldner = hendelse.personidenter.associateWith { barnRepository.findAllBySkyldner(it) }
        // Slår bare opp identer som finnes på et barn, fordi de fleste hendelser ikke gjelder noen her.
        val identerMedBarn =
            hendelse.personidenter.filter { barnSomKravhaver[it].orEmpty().isNotEmpty() || barnSomSkyldner[it].orEmpty().isNotEmpty() }
        if (identerMedBarn.isEmpty()) return
        // Hendelsen kommer like etter at identen er endret, så gjeldende ident hentes uten cache.
        // Når bidrag-person feiler eller PDL ikke kjenner identen, beholdes identen som er lagret.
        val gjeldendeIdent =
            KanoniskPersonidentitet
                .builder(identConsumer)
                .identer(identerMedBarn.map { Personident(it) })
                .brukGittIdentHvisBidragPersonFeiler()
                .buildBulk()
                .entries
                .associate { (ident, identitet) -> ident.verdi to identitet.gjeldende.verdi }
        identerMedBarn.forEach { personident ->
            val nyestePersonIdent = gjeldendeIdent[personident] ?: personident
            barnSomKravhaver[personident].orEmpty().forEach { barn ->
                secureLogger.debug {
                    "Behandler personhendelse og oppdaterer kravhaver ${barn.kravhaver} til $nyestePersonIdent."
                }
                barnRepository.save(barn.copy(kravhaver = nyestePersonIdent))
            }
            barnSomSkyldner[personident].orEmpty().forEach { barn ->
                secureLogger.debug {
                    "Behandler personhendelse og oppdaterer skyldner ${barn.skyldner} til $nyestePersonIdent."
                }
                barnRepository.save(barn.copy(skyldner = nyestePersonIdent))
            }
        }
    }
}
