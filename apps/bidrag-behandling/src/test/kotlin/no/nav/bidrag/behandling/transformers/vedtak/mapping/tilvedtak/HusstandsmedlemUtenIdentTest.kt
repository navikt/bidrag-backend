package no.nav.bidrag.behandling.transformers.vedtak.mapping.tilvedtak

import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.Bostatusperiode
import no.nav.bidrag.behandling.database.datamodell.Husstandsmedlem
import no.nav.bidrag.behandling.service.PersonService
import no.nav.bidrag.behandling.transformers.grunnlag.opprettInnhentetHusstandsmedlemGrunnlagHvisMangler
import no.nav.bidrag.behandling.transformers.grunnlag.tilGrunnlagPerson
import no.nav.bidrag.behandling.utils.stubPersonConsumer
import no.nav.bidrag.behandling.utils.testdata.opprettRolle
import no.nav.bidrag.behandling.utils.testdata.oppretteBehandling
import no.nav.bidrag.behandling.utils.testdata.testdataBM
import no.nav.bidrag.behandling.utils.testdata.testdataBP
import no.nav.bidrag.behandling.utils.testdata.testdataBarn1
import no.nav.bidrag.beregn.barnebidrag.BeregnSamværsklasseApi
import no.nav.bidrag.commons.web.mock.stubKodeverkProvider
import no.nav.bidrag.commons.web.mock.stubSjablonService
import no.nav.bidrag.domene.enums.diverse.Kilde
import no.nav.bidrag.domene.enums.grunnlag.Grunnlagstype
import no.nav.bidrag.domene.enums.person.Bostatuskode
import no.nav.bidrag.domene.enums.vedtak.Stønadstype
import no.nav.bidrag.transport.behandling.felles.grunnlag.InnhentetHusstandsmedlem
import no.nav.bidrag.transport.behandling.felles.grunnlag.innholdTilObjekt
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDate

class HusstandsmedlemUtenIdentTest {
    lateinit var mapping: BehandlingTilGrunnlagMappingV2
    lateinit var behandling: Behandling
    lateinit var barnA: Husstandsmedlem
    lateinit var barnB: Husstandsmedlem

    @BeforeEach
    fun init() {
        stubKodeverkProvider()
        mapping = BehandlingTilGrunnlagMappingV2(PersonService(stubPersonConsumer()), BeregnSamværsklasseApi(stubSjablonService()))
        behandling = oppretteBehandling(1, stønadstype = Stønadstype.BIDRAG)
        behandling.roller =
            mutableSetOf(
                opprettRolle(behandling, testdataBM, 1),
                opprettRolle(behandling, testdataBP, 2),
                opprettRolle(behandling, testdataBarn1, 3),
            )
        barnA = manueltHusstandsmedlemUtenIdent(101, "Barn A", LocalDate.parse("2024-07-02"), LocalDate.parse("2024-07-01"))
        barnB = manueltHusstandsmedlemUtenIdent(102, "Barn B", LocalDate.parse("2025-05-08"), LocalDate.parse("2025-05-01"))
        behandling.husstandsmedlem = mutableSetOf(barnA, barnB)
    }

    private fun manueltHusstandsmedlemUtenIdent(
        id: Long,
        navn: String,
        fødselsdato: LocalDate,
        bostatusFom: LocalDate,
    ): Husstandsmedlem {
        val husstandsmedlem =
            Husstandsmedlem(
                behandling = behandling,
                ident = null,
                navn = navn,
                fødselsdato = fødselsdato,
                perioder = mutableSetOf(),
                kilde = Kilde.MANUELL,
                id = id,
            )
        husstandsmedlem.perioder =
            mutableSetOf(
                Bostatusperiode(
                    husstandsmedlem = husstandsmedlem,
                    datoFom = bostatusFom,
                    datoTom = null,
                    bostatus = Bostatuskode.MED_FORELDER,
                    kilde = Kilde.MANUELL,
                    id = id,
                ),
            )
        return husstandsmedlem
    }

    private fun personobjekterUtenHusstandsmedlemmer() = behandling.roller.map { it.tilGrunnlagPerson() }.toSet()

    @Test
    fun `innhentet husstandsmedlem-grunnlag skal peke på hvert sitt barn når to barn mangler ident`(): Unit = mapping.run {
        val personA = barnA.tilGrunnlagPerson()
        val personB = barnB.tilGrunnlagPerson()
        // Samme personobjekter som byggGrunnlagForVedtak sender videre: roller + husstandsmedlemmer fra tilGrunnlagBostatus
        val personobjekter = personobjekterUtenHusstandsmedlemmer() + personA + personB

        val grunnlag =
            behandling.opprettInnhentetHusstandsmedlemGrunnlagHvisMangler(
                grunnlagsliste = emptySet(),
                personobjekter = personobjekter,
                byggForSøknadsbarn = behandling.søknadsbarn,
            )

        val gjelderPersonForManuelleBarn =
            grunnlag
                .filter { it.type == Grunnlagstype.INNHENTET_HUSSTANDSMEDLEM }
                .map { it.innholdTilObjekt<InnhentetHusstandsmedlem>().grunnlag.gjelderPerson }
                .filter { it?.contains("PERSON_HUSSTANDSMEDLEM") == true }
        assertSoftly {
            gjelderPersonForManuelleBarn shouldHaveSize 2
            gjelderPersonForManuelleBarn.toSet() shouldBe setOf(personA.referanse, personB.referanse)
            grunnlag.map { it.referanse }.toSet() shouldHaveSize grunnlag.size
        }
    }
}
