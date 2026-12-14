package no.nav.bidrag.bbm

import no.nav.bidrag.commons.util.IdentConsumer
import no.nav.bidrag.transport.person.Identgruppe
import no.nav.bidrag.transport.person.PersonidentDto
import no.nav.security.token.support.spring.test.EnableMockOAuth2Server
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.ApplicationContext
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.junit.jupiter.SpringExtension
import org.springframework.transaction.annotation.EnableTransactionManagement

@ExtendWith(SpringExtension::class)
@ContextConfiguration(classes = [BidragBBMLocal::class])
@SpringBootTest(classes = [BidragBBMLocal::class], webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@EnableMockOAuth2Server
@EnableTransactionManagement
class SpringTestRunner {
    @LocalServerPort
    protected var port: Int = 0

    @Autowired
    private lateinit var applicationContext: ApplicationContext

    @MockitoBean
    protected lateinit var identConsumer: IdentConsumer

    @BeforeEach
    fun mockIdentConsumer() {
        // Som standard kjenner bidrag-person bare den gitte identen. Tester som trenger flere identer, overstyrer dette.
        Mockito.`when`(identConsumer.hentPersonidenter(ArgumentMatchers.anyString())).thenAnswer {
            listOf(PersonidentDto(it.getArgument(0), false, Identgruppe.FOLKEREGISTERIDENT))
        }
        // Bulk-oppslaget svarer det samme som enkeltoppslaget for hver ident, så overstyringer av enkeltoppslaget gjelder også her.
        Mockito.`when`(identConsumer.hentPersonidenterBulk(ArgumentMatchers.anySet())).thenAnswer { kall ->
            kall.getArgument<Set<String>>(0).associateWith { ident -> identConsumer.hentPersonidenter(ident) ?: emptyList() }
        }
    }

    val rootUri get() = LOCALHOST + port

    protected fun getPort(): String = port.toString()

    companion object {
        private const val LOCALHOST = "http://localhost:"
    }
}
