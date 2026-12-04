@file:Suppress("ktlint")

package no.nav.bidrag.behandling.database.repository

import no.nav.bidrag.behandling.database.datamodell.Behandling
import no.nav.bidrag.behandling.database.datamodell.PrivatAvtale
import no.nav.bidrag.behandling.database.datamodell.Rolle
import no.nav.bidrag.behandling.database.datamodell.extensions.BehandlingMetadataDo.Companion.NOTATBESTILLINGER
import no.nav.bidrag.behandling.database.datamodell.extensions.BehandlingMetadataDo.Companion.OPPRETTELSE_AV_FF_BEHANDLING_FEILET
import no.nav.bidrag.behandling.database.datamodell.minified.BehandlingSimple
import no.nav.bidrag.behandling.database.datamodell.minified.RolleSimple
import no.nav.bidrag.behandling.behandlingNotFoundException
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.CrudRepository
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime
import java.util.Optional

interface BehandlingMedManglendeNotater {
    val id: Long
    val notatbestillinger: String?
}

interface BehandlingRepository : CrudRepository<Behandling, Long>, CustomBehandlingRepository {

    @Query("select b.deleted from behandling b where b.id = :behandlingsid", nativeQuery = true)
    fun erBehandlingSlettet(behandlingsid: Long): Boolean?

    @Modifying(flushAutomatically = true)
    @Query(
        """update behandling b set metadata = coalesce(b.metadata, hstore('')) || hstore(:metadataKey, :jsonValue) where b.id = :behandlingId and b.deleted = false""",
        nativeQuery = true,
    )
    fun lagreMetadataObjekt(
        @Param("behandlingId") behandlingId: Long,
        @Param("metadataKey") metadataKey: String,
        @Param("jsonValue") jsonValue: String,
    )

    @Modifying(flushAutomatically = true)
    @Query(
        """
        update behandling
        set metadata = coalesce(metadata, hstore('')) || hstore('$NOTATBESTILLINGER', :json)
        where id = :behandlingId and deleted = false and metadata -> '$NOTATBESTILLINGER' is null
        """,
        nativeQuery = true,
    )
    fun initialiserNotatbestillinger(behandlingId: Long, json: String)


    @Modifying
    @Query("update behandling set metadata = coalesce(metadata, hstore('')) || hstore(array['laster_grunnlag_async_status', 'laster_grunnlag_async_tidspunkt'], array['BESTILT', now()::text]) where id = :id and deleted = false", nativeQuery = true)
    fun oppdaterLasterGrunnlagStatus(id: Long)

    @Modifying(flushAutomatically = true)
    @Query("update behandling set metadata = coalesce(metadata, hstore('')) || hstore(array['laster_grunnlag_async_status', 'laster_grunnlag_async_tidspunkt'], array['FERDIG', now()::text]) where id = :id and deleted = false", nativeQuery = true)
    fun resetLasterGrunnlagStatus(id: Long)

    @Query(
        """
    SELECT new no.nav.bidrag.behandling.database.datamodell.minified.BehandlingSimple(
        b.id,
        b.soknadsid,
        b.virkningstidspunkt,
        b.søktFomDato,
        b.mottattdato,
        b.saksnummer,
        b.vedtakstype,
        b.søknadstype,
        b.omgjøringsdetaljer,
        b.stonadstype,
        b.engangsbeloptype,
        b.forholdsmessigFordeling
    )
    FROM behandling b

    WHERE b.id = :id
"""
    )
    fun findBehandlingSimpleData(id: Long): BehandlingSimple?

    @Query(
        """
    SELECT new no.nav.bidrag.behandling.database.datamodell.minified.RolleSimple(r.rolletype, r.ident, r.virkningstidspunkt) FROM rolle r WHERE r.behandling.id= :id
"""
    )
    fun findRolleSimpleData(id: Long): List<RolleSimple>

    @Query(
        """
    SELECT p FROM privat_avtale p inner join fetch p.person WHERE p.behandling.id= :id and p.rolle is null
"""
    )
    fun findPrivatAvtaleAndreBarn(id: Long): List<PrivatAvtale>


    fun findBehandlingSimple(id: Long): BehandlingSimple {
        val behandling = findBehandlingSimpleData(id) ?: behandlingNotFoundException(id)
        val roller = findRolleSimpleData(id)
        val privatAvtaleAndreBarn = findPrivatAvtaleAndreBarn(id)
        val harPrivatAvtaleAndreBarn = privatAvtaleAndreBarn.isNotEmpty()
        val privatAvtaleAndreBarnIdenter = privatAvtaleAndreBarn.mapNotNull { it.person?.ident }
        return behandling.copy(roller = roller, harPrivatAvtaleAndreBarn = harPrivatAvtaleAndreBarn, privatAvtaleAndreBarnIdenter = privatAvtaleAndreBarnIdenter)
    }

    fun findBehandlingById(id: Long): Optional<Behandling>

    // Låser behandlingen og eventuell FF-hovedbehandling ut transaksjonen slik at samtidige oppdateringer kjøres etter hverandre.
    // Må kalles før behandlingen lastes for at transaksjonen skal se siste committede tilstand.
    @Query(
        value = """
        WITH hoved AS (
            SELECT (bb.forholdsmessig_fordeling->>'behandlesAvBehandling')::bigint AS id FROM behandling bb WHERE bb.id = :behandlingId and bb.deleted is false
        )
        SELECT b.id FROM behandling b
        WHERE b.id = :behandlingId OR b.id = (SELECT id FROM hoved) and b.deleted is false
        ORDER BY CASE WHEN b.id = (SELECT id FROM hoved) THEN 0 ELSE 1 END, b.id
        FOR UPDATE
    """,
        nativeQuery = true,
    )
    fun låsBehandlingForOppdatering(@Param("behandlingId") behandlingId: Long): List<Long>

    @Query("select b.saksnummer from behandling b where b.id = :behandlingId")
    fun hentSaksnummer(@Param("behandlingId") behandlingId: Long): String?

    @Query(
        """
        select b.* from behandling b
        where b.saksnummer = :saksnummer
          and b.deleted = false
          and b.vedtak_detaljer is null
          and (
              b.behandler_enhet in (:fraEnheter)
              or b.forholdsmessig_fordeling->>'overførtTilEnhet' in (:fraEnheter)
          )
        """,
        nativeQuery = true,
    )
    fun finnÅpneBehandlingerForEnhetsbytte(
        @Param("saksnummer") saksnummer: String,
        @Param("fraEnheter") fraEnheter: Set<String>,
    ): List<Behandling>

    @Query(
        value = """
        select distinct b.id
        from rolle r
        join behandling b on b.id = r.behandling_id
        where b.deleted = false and b.vedtak_detaljer is null and r.deleted = false
          and r.forholdsmessig_fordeling->>'tilhørerSak' = :saksnummer
        """,
        nativeQuery = true,
    )
    fun finnÅpneBehandlingerMedFFRolleForSak(@Param("saksnummer") saksnummer: String): List<Long>

    fun findFirstBySoknadsid(soknadsId: Long): Behandling?

    // Ikke erstatt meg med "delete(behandling)"
    // Midlertidlig løsning ved testing.
    // "delete(behandling)" sletter inntekter/grunnlag/husstandsmedlem/sivilstand som gjør at det vanskelig å gjenskape det testerne har behandlet før sletting
    // Behandling slettes hvis vedtak fattes gjennom Bisys
    @Modifying
    @Query("update behandling b set deleted = true, slettet_tidspunkt = now() where b.id = :behandlingsid or (forholdsmessig_fordeling is not null and (b.forholdsmessig_fordeling->>'behandlesAvBehandling'::text = (:behandlingsid)::text))", nativeQuery = true)
    fun logiskSlett(behandlingsid: Long)


    @Query("select b.* from behandling b where b.id = :behandlingsid", nativeQuery = true)
    fun hentBehandlingInkludertSlettet(behandlingsid: Long): Behandling?

    @Query("select r.* from rolle r where r.behandling_id = :behandlingsid", nativeQuery = true)
    fun hentRollerInkludertSlettet(behandlingsid: Long): List<Rolle>

    // FF-behandlinger som ikke er hovedbehandling ignoreres fordi notatet lagres på hovedbehandlingen
    @Query(
        """
        select b.id, b.metadata -> '$NOTATBESTILLINGER' as notatbestillinger
        from behandling b
        where b.id > :etterId and b.deleted = false and b.vedtaksid is not null
          and (
              (
                  b.metadata -> '$NOTATBESTILLINGER' is null
                  and b.notat_journalpost_id is null and b.vedtakstidspunkt >= :etterDato
                  and b.vedtakstype != 'ALDERSJUSTERING'
                  and (b.forholdsmessig_fordeling is null or b.forholdsmessig_fordeling ->> 'erHovedbehandling' = 'true')
              )
              or (
                  b.metadata -> '$NOTATBESTILLINGER' is not null
                  and b.vedtakstidspunkt >= :etterDato
                  and b.vedtakstidspunkt <= :førDato
                  and exists (
                      select 1
                      from jsonb_array_elements(cast(b.metadata -> '$NOTATBESTILLINGER' as jsonb)) as bestilling
                      where bestilling ->> 'journalpostId' is null
                  )
              )
          )
        order by b.id
        limit :batchstørrelse
        """,
        nativeQuery = true,
    )
    fun hentBehandlingerSomManglerNotater(
        etterDato: LocalDateTime,
        førDato: LocalDateTime,
        etterId: Long,
        batchstørrelse: Int,
    ): List<BehandlingMedManglendeNotater>


    @Query(
        "select * from behandling b " +
            "where jsonb_path_exists(b.forsendelse_bestillinger, '\$.bestillinger[*] ? (@.feilBegrunnelse != null)')" +
            " and jsonb_path_exists(b.forsendelse_bestillinger, '\$.bestillinger[*] ? (@.antallForsøkOpprettEllerDistribuer < 10)') and b.vedtakstype = 'ALDERSJUSTERING' and b.vedtaksid is not null",
        nativeQuery = true,
    )
    fun hentBehandlingerHvorDistribusjonAvForsendelseFeilet(): List<Behandling>

    @Query(
        "select * from behandling b " +
            "where jsonb_path_exists(b.forsendelse_bestillinger, '\$.bestillinger[*] ? (@.forsendelseId == \$forsendelseId)', jsonb_build_object('forsendelseId', :forsendelseId)) " +
            "and b.vedtakstype = 'ALDERSJUSTERING' and b.vedtaksid is not null",
        nativeQuery = true,
    )
    fun hentBehandlingerSomInneholderBestillingMedForsendelseId(
        @Param("forsendelseId") forsendelseId: Long,
    ): List<Behandling>

//    @Query(
//        """
//            SELECT b.* FROM behandling b JOIN rolle br ON br.behandling_id = b.id
//            WHERE b.stonadstype is not null and br.rolletype = 'BIDRAGSPLIKTIG' AND br.ident = :bpIdent and b.deleted is false and b.vedtak_detaljer is null
//            and b.id != :ignorerBehandling and (b.forholdsmessig_fordeling is null or b.forholdsmessig_fordeling ->> 'erHovedbehandling' = 'true')""",
//        nativeQuery = true,
//    )
    @Query(
        """
            SELECT b.* FROM behandling b JOIN rolle br ON br.behandling_id = b.id 
            WHERE b.stonadstype is not null and br.rolletype = 'BIDRAGSPLIKTIG' AND br.ident = :bpIdent and b.deleted is false and b.vedtak_detaljer is null 
            and b.id != :ignorerBehandling and b.forholdsmessig_fordeling is null""",
        nativeQuery = true,
    )
    fun finnÅpneBidragsbehandlingerForBp(
        @Param("bpIdent") bpIdent: String,
        @Param("ignorerBehandling") ignorerBehandling: Long,
    ): List<Behandling>

    @Query(
        "SELECT CASE WHEN EXISTS (SELECT 1 FROM behandling b WHERE b.id = :behandlingId AND b.forholdsmessigFordeling IS NOT NULL) THEN TRUE ELSE FALSE END",
    )
    fun erIForholdsmessigFordeling(
        @Param("behandlingId") behandlingId: Long,
    ): Boolean

    @Query(
        "SELECT b FROM behandling b JOIN b.roller bp JOIN b.roller barn " +
            "WHERE barn.rolletype = 'BARN' AND barn.ident = :barnIdent and b.deleted is false and b.vedtakDetaljer is null",
    )
    fun finnÅpneBidragsbehandlingerForBarn(
        @Param("barnIdent") barnIdent: String,
    ): List<Behandling>

    @Query(
        value = """
        SELECT b.* FROM behandling b
        JOIN rolle br ON br.behandling_id = b.id
        WHERE br.rolletype = 'BIDRAGSPLIKTIG'
          AND br.ident = :bpIdent
          AND b.deleted = false
          AND b.vedtak_detaljer IS NULL
          AND b.forholdsmessig_fordeling IS not NULL AND (b.forholdsmessig_fordeling->>'erHovedbehandling') = 'true'
    """,
        nativeQuery = true,
    )
    fun finnÅpneBidragsbehandlingerForBpMedFF(
        @Param("bpIdent") bpIdent: String,
    ): List<Behandling>

    @Query(
        value = """
        SELECT DISTINCT b.id FROM behandling b
        JOIN rolle br ON br.behandling_id = b.id
        WHERE br.rolletype = 'BIDRAGSPLIKTIG'
          AND br.ident = :bpIdent
          AND b.deleted = false
          AND b.vedtak_detaljer IS NULL
          AND b.forholdsmessig_fordeling IS not NULL AND (b.forholdsmessig_fordeling->>'erHovedbehandling') = 'true'
    """,
        nativeQuery = true,
    )
    fun finnIdÅpneBidragsbehandlingerForBpMedFF(
        @Param("bpIdent") bpIdent: String,
    ): List<Long>

    @Query(
        value = """
        SELECT b.* FROM behandling b
        JOIN rolle br ON br.behandling_id = b.id
        WHERE br.rolletype = 'BIDRAGSPLIKTIG'
          AND br.ident = :bpIdent
          and ((:opprinneligVedtakId is not null and b.klagedetaljer is not null) or (:opprinneligVedtakId is null and b.klagedetaljer is null))
          AND b.deleted = false
          AND b.vedtakstidspunkt IS NULL
          and (:opprinneligVedtakId is null or (b.klagedetaljer ->> 'opprinneligVedtakId') = (:opprinneligVedtakId)::text)
          and (:omgjørVedtakId is null or (b.klagedetaljer ->> 'omgjørVedtakId') = (:omgjørVedtakId)::text)
          AND b.forholdsmessig_fordeling IS not NULL AND (b.forholdsmessig_fordeling->>'erHovedbehandling') = 'true'
       limit 1
    """,
        nativeQuery = true,
    )
    fun finnHovedbehandlingForBpVedFF(
        @Param("bpIdent") bpIdent: String,
        @Param("opprinneligVedtakId") opprinneligVedtakId: Int? = null,
        @Param("omgjørVedtakId") omgjørVedtakId: Int? = null,
    ): Behandling?

    @Query(
        value = """
        SELECT b.* FROM behandling b
        WHERE b.deleted = false
          AND ((b.forholdsmessig_fordeling->>'behandlesAvBehandling')::bigint = :behandlingId or b.id = :behandlingId)
        ORDER BY b.id
    """,
        nativeQuery = true,
    )
    fun finnAlleRelaterteBehandlinger(
        @Param("behandlingId") behandlingId: Long,
    ): List<Behandling>


    // For debugging
    @Query("select b.* from behandling b inner join public.rolle r on b.id = r.behandling_id where r.rolletype = 'BARN' and virkningstidspunkt is null and b.stonadstype = 'BIDRAG' and b.deleted = false and b.vedtaksid is null", nativeQuery = true)
    fun hentBehandlingerHvorBarnVirkningIkkeErSatt(): List<Behandling>

    @Modifying
    @Query("update underholdskostnad u set rolle_id = null where u.rolle_id is not null and exists (select 1 from rolle r where r.id = u.rolle_id and r.behandling_id != u.behandling_id) and u.behandling_id = :behandling_id", nativeQuery = true)
    fun settUnderholdskostnadRolleTilNull(behandling_id: Long)

    @Modifying
    @Query(
        "update behandling b set metadata = coalesce(b.metadata, hstore('')) || hstore('opprettelseEllerOppdateringAvFFFeilet', 'true') where b.id = :behandling_id",
        nativeQuery = true
    )
    fun markerOpprettelseAvFFFeilet(behandling_id: Long)

    @Query(
        "select b.id from behandling b where b.deleted = true and b.metadata -> 'opprettelseEllerOppdateringAvFFFeilet' = 'true'",
        nativeQuery = true
    )
    fun hentIdSlettedeBehandlingerHvorOpprettelseAvFFFeilet(): List<Long>

    @Modifying(flushAutomatically = true)
    @Query(
        "update behandling b set metadata = coalesce(b.metadata, hstore('')) || hstore('opprettelseEllerOppdateringAvFFFeilet', 'false') where b.id = :behandling_id",
        nativeQuery = true
    )
    fun resetOpprettelseAvFFFeilet(behandling_id: Long)

    @Modifying
    @Query(
        "update behandling b set metadata = coalesce(b.metadata, hstore('')) || hstore('oppdateringAvFFRollerFeilet', :data) where b.id = :behandling_id",
        nativeQuery = true
    )
    fun markerOppdateringFFRollerFeilet(behandling_id: Long, data: String)

    @Modifying(flushAutomatically = true)
    @Query(
        "update behandling b set metadata = coalesce(b.metadata, hstore('')) || hstore('$OPPRETTELSE_AV_FF_BEHANDLING_FEILET', :data) where b.id = :behandling_id",
        nativeQuery = true
    )
    fun markerOpprettelseAvFFBehandlingFeilet(behandling_id: Long, data: String)
}
