package cl.automarca.buk.domain

import java.time.ZoneId
import java.time.ZonedDateTime

val ZONA: ZoneId = ZoneId.of("America/Santiago")

fun interface Reloj {
    fun ahora(): ZonedDateTime
}

object RelojSistema : Reloj {
    override fun ahora(): ZonedDateTime = ZonedDateTime.now(ZONA)
}
