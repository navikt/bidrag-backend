package no.nav.bidrag.reisekostnad.integrasjon.bidrag.person;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;
import no.nav.bidrag.reisekostnad.feilhåndtering.Persondatafeil;
import no.nav.bidrag.transport.person.Identgruppe;
import no.nav.bidrag.transport.person.PersonidentDto;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

class BidragPersonkonsumentTest {

  private final RestTemplate restTemplate = mock(RestTemplate.class);
  private final BidragPersonkonsument bidragPersonkonsument = new BidragPersonkonsument(restTemplate);

  @Test
  @SuppressWarnings("unchecked")
  void skalKasteFeilNårPdlIkkeKjennerIdenten() {
    when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), any(ParameterizedTypeReference.class)))
        .thenReturn(ResponseEntity.noContent().build(), ResponseEntity.ok(List.<PersonidentDto>of()));

    // Statusen sendes videre til klienten, så den må være en feilstatus også når bidrag-person svarer 204.
    assertThatThrownBy(() -> bidragPersonkonsument.hentAlleIdenter("01017512345")).isInstanceOf(Persondatafeil.class)
        .extracting("httpStatus").isEqualTo(HttpStatus.NOT_FOUND);
    assertThatThrownBy(() -> bidragPersonkonsument.hentAlleIdenter("01017512345")).isInstanceOf(Persondatafeil.class)
        .extracting("httpStatus").isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  @SuppressWarnings("unchecked")
  void skalHenteIdenteneTilFlerePersonerIEttKall() {
    when(restTemplate.exchange(eq("/bidrag-person/personidenter/bulk"), eq(HttpMethod.POST), any(HttpEntity.class),
        any(ParameterizedTypeReference.class)))
        .thenReturn(ResponseEntity.ok(Map.of(
            "01011512345", List.of(new PersonidentDto("01011512345", false, Identgruppe.FOLKEREGISTERIDENT),
                new PersonidentDto("41011512345", true, Identgruppe.FOLKEREGISTERIDENT)),
            "02021612345", List.of(new PersonidentDto("02021612345", false, Identgruppe.FOLKEREGISTERIDENT)))));

    var identer = bidragPersonkonsument.hentAlleIdenterBulk(Set.of("01011512345", "02021612345"));

    assertThat(identer).isEqualTo(Map.of(
        "01011512345", Set.of("01011512345", "41011512345"),
        "02021612345", Set.of("02021612345")));
  }

  @Test
  @SuppressWarnings("unchecked")
  void skalKasteFeilNårPdlIkkeKjennerEnAvIdentene() {
    when(restTemplate.exchange(eq("/bidrag-person/personidenter/bulk"), eq(HttpMethod.POST), any(HttpEntity.class),
        any(ParameterizedTypeReference.class)))
        .thenReturn(ResponseEntity.ok(Map.of(
            "01011512345", List.of(new PersonidentDto("01011512345", false, Identgruppe.FOLKEREGISTERIDENT)))));

    assertThatThrownBy(() -> bidragPersonkonsument.hentAlleIdenterBulk(Set.of("01011512345", "02021612345")))
        .isInstanceOf(Persondatafeil.class)
        .extracting("httpStatus").isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void skalIkkeKalleBidragPersonUtenIdenter() {
    assertThat(bidragPersonkonsument.hentAlleIdenterBulk(Set.of())).isEmpty();

    verifyNoInteractions(restTemplate);
  }
}
