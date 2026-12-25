package no.nav.bidrag.oppgave.config

import io.micrometer.core.instrument.MeterRegistry
import no.nav.bidrag.mdc.CallIdClientRequestInterceptor
import no.nav.bidrag.oppgave.consumer.oppgaveapi.OppgaveClient
import no.nav.bidrag.oppgave.consumer.oppgaveapi.OppgaveProperties
import no.nav.bidrag.oppgave.consumer.organisasjon.OrganisasjonClient
import no.nav.bidrag.oppgave.consumer.sak.BidragSakConsumer
import no.nav.bidrag.oppgave.service.FlyttOppgaverService
import no.nav.bidrag.oppgave.service.SøknadsoppgaveService
import no.nav.bidrag.texas.NaisTokenService
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.client.RestClient
import java.time.Clock

@Configuration
class OppgaveM2MConfig {
    @Bean
    internal fun flyttOppgaverService(
        oppgaveProperties: OppgaveProperties,
        tokenService: NaisTokenService,
        meterRegistry: MeterRegistry,
        @Value("\${app.organisasjon.url:http://bidrag-organisasjon}") organisasjonUrl: String,
        @Value("\${app.organisasjon.audience:}") organisasjonAudience: String,
        @Value("\${app.sak.url:http://bidrag-sak}") sakUrl: String,
        @Value("\${app.sak.audience:}") sakAudience: String,
    ): FlyttOppgaverService = FlyttOppgaverService(
        BidragSakConsumer(maskinKlient(RestClient.builder(), sakUrl, sakAudience, tokenService)),
        OppgaveClient(maskinKlient(RestClient.builder(), oppgaveProperties.url, oppgaveProperties.audience, tokenService)),
        OrganisasjonClient(maskinKlient(RestClient.builder(), organisasjonUrl, organisasjonAudience, tokenService)),
        Clock.systemDefaultZone(),
        meterRegistry,
    )

    @Bean
    internal fun søknadsoppgaveService(
        oppgaveProperties: OppgaveProperties,
        tokenService: NaisTokenService,
        @Value("\${app.sak.url:http://bidrag-sak}") sakUrl: String,
        @Value("\${app.sak.audience:}") sakAudience: String,
    ): SøknadsoppgaveService = SøknadsoppgaveService(
        BidragSakConsumer(maskinKlient(RestClient.builder(), sakUrl, sakAudience, tokenService)),
        OppgaveClient(maskinKlient(RestClient.builder(), oppgaveProperties.url, oppgaveProperties.audience, tokenService)),
        Clock.systemDefaultZone(),
    )

    internal fun maskinKlient(builder: RestClient.Builder, url: String, audience: String, tokenService: NaisTokenService): RestClient = builder
        .baseUrl(url)
        .requestInterceptor(CallIdClientRequestInterceptor("X-Correlation-ID"))
        .requestInterceptor { request, body, execution ->
            request.headers.setBearerAuth(tokenService.m2mToken(audience))
            execution.execute(request, body)
        }
        .build()
}
