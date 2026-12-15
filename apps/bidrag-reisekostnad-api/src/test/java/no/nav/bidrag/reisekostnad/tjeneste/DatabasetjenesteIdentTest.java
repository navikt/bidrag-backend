package no.nav.bidrag.reisekostnad.tjeneste;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Optional;
import java.util.Set;
import no.nav.bidrag.reisekostnad.database.dao.BarnDao;
import no.nav.bidrag.reisekostnad.database.dao.ForelderDao;
import no.nav.bidrag.reisekostnad.database.dao.ForespørselDao;
import no.nav.bidrag.reisekostnad.database.dao.OppgavebestillingDao;
import no.nav.bidrag.reisekostnad.database.datamodell.Barn;
import no.nav.bidrag.reisekostnad.database.datamodell.Deaktivator;
import no.nav.bidrag.reisekostnad.database.datamodell.Forelder;
import no.nav.bidrag.reisekostnad.database.datamodell.Forespørsel;
import no.nav.bidrag.reisekostnad.feilhåndtering.Valideringsfeil;
import no.nav.bidrag.reisekostnad.integrasjon.bidrag.person.BidragPersonkonsument;
import no.nav.bidrag.reisekostnad.tjeneste.støtte.Mapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Samtykke og tilbaketrekking når en part er lagret med en tidligere ident og bruker en ny ident.
 */
class DatabasetjenesteIdentTest {

  private static final int ID_FORESPØRSEL = 1;
  private static final String HOVEDPART_TIDLIGERE = "41017512345";
  private static final String HOVEDPART_NY = "01017512345";
  private static final String MOTPART_TIDLIGERE = "42027612345";
  private static final String MOTPART_NY = "02027612345";
  private static final String ANNEN_PERSON = "03038012345";

  private final ForespørselDao forespørselDao = mock(ForespørselDao.class);
  private final BidragPersonkonsument bidragPersonkonsument = mock(BidragPersonkonsument.class);
  private Databasetjeneste databasetjeneste;
  private Forespørsel forespørsel;

  @BeforeEach
  void setUp() {
    databasetjeneste = new Databasetjeneste(mock(BarnDao.class), mock(ForelderDao.class), forespørselDao, mock(OppgavebestillingDao.class),
        new SimpleMeterRegistry(), mock(Mapper.class), bidragPersonkonsument);
    forespørsel = Forespørsel.builder()
        .id(ID_FORESPØRSEL)
        .hovedpart(Forelder.builder().personident(HOVEDPART_TIDLIGERE).build())
        .motpart(Forelder.builder().personident(MOTPART_TIDLIGERE).build())
        .barn(Set.of(Barn.builder().personident("04041512345").build()))
        .kreverSamtykke(true)
        .build();
    when(forespørselDao.henteAktivForespørsel(ID_FORESPØRSEL)).thenReturn(Optional.of(forespørsel));
    when(bidragPersonkonsument.hentAlleIdenter(HOVEDPART_NY)).thenReturn(Set.of(HOVEDPART_NY, HOVEDPART_TIDLIGERE));
    when(bidragPersonkonsument.hentAlleIdenter(MOTPART_NY)).thenReturn(Set.of(MOTPART_NY, MOTPART_TIDLIGERE));
    when(bidragPersonkonsument.hentAlleIdenter(ANNEN_PERSON)).thenReturn(Set.of(ANNEN_PERSON));
  }

  @Test
  void motpartSkalKunneSamtykkeMedNyIdent() {
    databasetjeneste.giSamtykke(ID_FORESPØRSEL, MOTPART_NY);

    assertThat(forespørsel.getSamtykket()).isNotNull();
  }

  @Test
  void annenPersonSkalIkkeKunneSamtykke() {
    assertThatThrownBy(() -> databasetjeneste.giSamtykke(ID_FORESPØRSEL, ANNEN_PERSON)).isInstanceOf(Valideringsfeil.class);

    assertThat(forespørsel.getSamtykket()).isNull();
  }

  @Test
  void hovedpartSkalKunneTrekkeForespørselMedNyIdent() {
    databasetjeneste.deaktivereForespørsel(ID_FORESPØRSEL, HOVEDPART_NY);

    assertThat(forespørsel.getDeaktivertAv()).isEqualTo(Deaktivator.HOVEDPART);
  }

  @Test
  void motpartSkalKunneTrekkeForespørselMedNyIdent() {
    databasetjeneste.deaktivereForespørsel(ID_FORESPØRSEL, MOTPART_NY);

    assertThat(forespørsel.getDeaktivertAv()).isEqualTo(Deaktivator.MOTPART);
  }

  @Test
  void annenPersonSkalIkkeKunneTrekkeForespørsel() {
    assertThatThrownBy(() -> databasetjeneste.deaktivereForespørsel(ID_FORESPØRSEL, ANNEN_PERSON)).isInstanceOf(Valideringsfeil.class);

    assertThat(forespørsel.getDeaktivert()).isNull();
  }
}
