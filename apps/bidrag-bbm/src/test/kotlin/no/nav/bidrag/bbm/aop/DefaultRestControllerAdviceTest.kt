package no.nav.bidrag.bbm.aop

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException

class DefaultRestControllerAdviceTest {
    @Test
    fun `skal beholde conflict-status fra ResponseStatusException`() {
        val response = DefaultRestControllerAdvice().handleResponseStatusException(
            ResponseStatusException(HttpStatus.CONFLICT, "Målenheten er ikke sakens eierfogd"),
        )

        response.statusCode shouldBe HttpStatus.CONFLICT
    }
}
