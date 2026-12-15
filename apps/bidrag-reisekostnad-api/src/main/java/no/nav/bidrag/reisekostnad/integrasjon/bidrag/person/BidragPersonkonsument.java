package no.nav.bidrag.reisekostnad.integrasjon.bidrag.person;

import static no.nav.bidrag.reisekostnad.feilhåndtering.Feilkode.PDL_FEIL;
import static no.nav.bidrag.reisekostnad.feilhåndtering.Feilkode.PDL_PERSON_IKKE_FUNNET;
import static no.nav.bidrag.commons.util.LogSanitizerKt.sanitizeForLog;
import static no.nav.bidrag.reisekostnad.konfigurasjon.Applikasjonskonfig.SIKKER_LOGG;
import static no.nav.bidrag.reisekostnad.konfigurasjon.Cachekonfig.CACHE_FAMILIE;
import static no.nav.bidrag.reisekostnad.konfigurasjon.Cachekonfig.CACHE_PERSON;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import no.nav.bidrag.domene.ident.Personident;
import no.nav.bidrag.reisekostnad.feilhåndtering.Persondatafeil;
import no.nav.bidrag.reisekostnad.integrasjon.bidrag.person.api.HentFamilieRespons;
import no.nav.bidrag.reisekostnad.integrasjon.bidrag.person.api.HentPersoninfoRespons;
import no.nav.bidrag.reisekostnad.konfigurasjon.cache.UserCacheable;
import no.nav.bidrag.transport.person.HentePersonidenterBulkRequest;
import no.nav.bidrag.transport.person.HentePersonidenterRequest;
import no.nav.bidrag.transport.person.Identgruppe;
import no.nav.bidrag.transport.person.PersonRequest;
import no.nav.bidrag.transport.person.PersonidentDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

@Slf4j
@Component
public class BidragPersonkonsument {

  public static final String ENDEPUNKT_MOTPART_BARN_RELASJON = "/motpartbarnrelasjon";
  public static final String ENDEPUNKT_PERSONINFO = "/informasjon";
  public static final String ENDEPUNKT_PERSONIDENTER = "/personidenter";
  public static final String ENDEPUNKT_PERSONIDENTER_BULK = "/personidenter/bulk";
  public static final String BIDRAG_PERSON_KONTEKSTROT = "/bidrag-person";
  private final RestTemplate clientCredentialsRestTemplate;

  public static final String FORMAT_FØDSELSDATO = "yyyy-MM-dd";

  @Autowired
  public BidragPersonkonsument(@Qualifier("bidrag-person-azure-client-credentials") RestTemplate clientCredentialsRestTemplate) {
    this.clientCredentialsRestTemplate = clientCredentialsRestTemplate;
  }

  @UserCacheable(CACHE_FAMILIE)
  @Retryable(value = Exception.class, backoff = @Backoff(delay = 5000, multiplier = 2.0))
  public Optional<HentFamilieRespons> hentFamilie(String personident) {
    var forespørsel = new PersonRequest(new Personident(personident));

    try {
      var hentFamilieRespons = clientCredentialsRestTemplate.exchange(BIDRAG_PERSON_KONTEKSTROT + ENDEPUNKT_MOTPART_BARN_RELASJON, HttpMethod.POST,
          new HttpEntity<>(forespørsel),
          HentFamilieRespons.class);
      return Optional.of(hentFamilieRespons).map(ResponseEntity::getBody);
    } catch (HttpStatusCodeException hsce) {
      if (HttpStatus.NOT_FOUND.equals(hsce.getStatusCode())) {
        SIKKER_LOGG.warn("Kall mot bidrag-person for henting av familierelasjoner returnerte httpstatus {} for personident {}",
            hsce.getStatusCode(), sanitizeForLog(personident));
        throw new Persondatafeil(PDL_PERSON_IKKE_FUNNET, hsce.getStatusCode());
      } else {
        SIKKER_LOGG.warn("Kall mot bidrag-person for henting av familierelasjoner returnerte httpstatus {} for personident {}", hsce.getStatusCode(),
            sanitizeForLog(personident));
        throw new Persondatafeil(PDL_FEIL, hsce.getStatusCode());
      }
    }
  }

  /**
   * Henter alle folkeregisteridentene og NPID-ene til personen, også historiske, slik at data som er lagret på en tidligere ident
   * for samme person, også blir funnet. Svaret inneholder alltid den gitte identen. Kaster Persondatafeil når bidrag-person feiler
   * eller PDL ikke kjenner identen, fordi et oppslag med bare den gitte identen kan gå glipp av data uten at noen merker det.
   */
  @Retryable(value = Exception.class, backoff = @Backoff(delay = 1000, multiplier = 2.0))
  public Set<String> hentAlleIdenter(String personident) {
    var forespørsel = new HentePersonidenterRequest(personident, Set.of(Identgruppe.FOLKEREGISTERIDENT, Identgruppe.NPID), true);
    try {
      var respons = clientCredentialsRestTemplate.exchange(BIDRAG_PERSON_KONTEKSTROT + ENDEPUNKT_PERSONIDENTER, HttpMethod.POST,
          new HttpEntity<>(forespørsel), new ParameterizedTypeReference<List<PersonidentDto>>() {
          });
      var personidenter = respons.getBody();
      if (personidenter == null || personidenter.isEmpty()) {
        // bidrag-person svarer 204 når PDL ikke kjenner identen. Statusen sendes videre til klienten, så den må være en feilstatus.
        SIKKER_LOGG.warn("Fant ingen identer i bidrag-person for personident {}", sanitizeForLog(personident));
        throw new Persondatafeil(PDL_PERSON_IKKE_FUNNET, HttpStatus.NOT_FOUND);
      }
      var identer = new HashSet<String>();
      identer.add(personident);
      personidenter.forEach(ident -> identer.add(ident.getIdent()));
      return identer;
    } catch (HttpStatusCodeException hsce) {
      SIKKER_LOGG.warn("Kall mot bidrag-person for henting av identer returnerte httpstatus {} for personident {}", hsce.getStatusCode(),
          sanitizeForLog(personident));
      var feilkode = HttpStatus.NOT_FOUND.equals(hsce.getStatusCode()) ? PDL_PERSON_IKKE_FUNNET : PDL_FEIL;
      throw new Persondatafeil(feilkode, hsce.getStatusCode());
    }
  }

  /**
   * Som [hentAlleIdenter], for flere personer i ett kall. Svaret har én oppføring for hver gitt ident, og hver oppføring inneholder alltid
   * den gitte identen. Kaster Persondatafeil når bidrag-person feiler eller PDL ikke kjenner en av identene.
   */
  @Retryable(value = Exception.class, backoff = @Backoff(delay = 1000, multiplier = 2.0))
  public Map<String, Set<String>> hentAlleIdenterBulk(Set<String> personidenter) {
    if (personidenter.isEmpty()) {
      return Map.of();
    }
    var forespørsel = new HentePersonidenterBulkRequest(personidenter, Set.of(Identgruppe.FOLKEREGISTERIDENT, Identgruppe.NPID), true);
    try {
      var respons = clientCredentialsRestTemplate.exchange(BIDRAG_PERSON_KONTEKSTROT + ENDEPUNKT_PERSONIDENTER_BULK, HttpMethod.POST,
          new HttpEntity<>(forespørsel), new ParameterizedTypeReference<Map<String, List<PersonidentDto>>>() {
          });
      var svar = respons.getBody() == null ? Map.<String, List<PersonidentDto>>of() : respons.getBody();
      var identerPerPerson = new HashMap<String, Set<String>>();
      for (var personident : personidenter) {
        var identerTilPersonen = svar.get(personident);
        if (identerTilPersonen == null || identerTilPersonen.isEmpty()) {
          SIKKER_LOGG.warn("Fant ingen identer i bidrag-person for personident {}", sanitizeForLog(personident));
          throw new Persondatafeil(PDL_PERSON_IKKE_FUNNET, HttpStatus.NOT_FOUND);
        }
        var identer = new HashSet<String>();
        identer.add(personident);
        identerTilPersonen.forEach(ident -> identer.add(ident.getIdent()));
        identerPerPerson.put(personident, identer);
      }
      return identerPerPerson;
    } catch (HttpStatusCodeException hsce) {
      SIKKER_LOGG.warn("Kall mot bidrag-person for henting av identer i bulk returnerte httpstatus {}", hsce.getStatusCode());
      var feilkode = HttpStatus.NOT_FOUND.equals(hsce.getStatusCode()) ? PDL_PERSON_IKKE_FUNNET : PDL_FEIL;
      throw new Persondatafeil(feilkode, hsce.getStatusCode());
    }
  }

  @UserCacheable(CACHE_PERSON)
  @Retryable(value = Exception.class, backoff = @Backoff(delay = 1000, multiplier = 2.0))
  public HentPersoninfoRespons hentPersoninfo(String personident) {
    var forespørsel = new PersonRequest(new Personident(personident));
    try {
      var hentPersoninfo = clientCredentialsRestTemplate.exchange(BIDRAG_PERSON_KONTEKSTROT + ENDEPUNKT_PERSONINFO, HttpMethod.POST,
          new HttpEntity<>(forespørsel),
          HentPersoninfoRespons.class);
      return hentPersoninfo.getBody();
    } catch (HttpStatusCodeException hsce) {
      SIKKER_LOGG.warn("Kall mot bidrag-person for henting av personinfo returnerte httpstatus {} for personident {}", hsce.getStatusCode(),
          sanitizeForLog(personident), hsce);
      var feilkode = HttpStatus.NOT_FOUND.equals(hsce.getStatusCode()) ? PDL_PERSON_IKKE_FUNNET : PDL_FEIL;
      throw new Persondatafeil(feilkode, hsce.getStatusCode());
    }
  }
}
