package cl.automarca.buk.scheduler

import cl.automarca.buk.data.DiferidoRepository
import cl.automarca.buk.domain.MarcaDiferida
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.ZONA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZonedDateTime

/**
 * [GestorDiferidas] no decide nada —eso es [PoliticaDiferida], puro y probado
 * aparte— pero sí ordena los efectos, y el ORDEN es lo que sostiene las dos
 * propiedades de seguridad del proyecto:
 *
 * 1. Una marca nunca se despacha dos veces ⇒ la diferida se consume ANTES de
 *    despachar, y solo se despacha si consumir tuvo éxito de verdad.
 * 2. Una marca omitida nunca es silenciosa ⇒ todo camino que consume una diferida
 *    deja una fila y un aviso, incluso cuando el despacho mismo falla.
 *
 * Ambas eran, hasta la ronda 1 de la revisión, documentación sin prueba: el
 * repositorio real descartaba el `Boolean` de `commit()`, así que `consumir`
 * devolvía `true` pase lo que pase y la guarda "solo despachar si el borrado llegó
 * a disco" no existía. [RepoFalso.fallarBorrado] es la regresión directa de eso, y
 * [RepoFalso.fallarGuardado] cubre la otra mitad del mismo contrato: una espera que
 * no llegó a disco no se le puede prometer al usuario.
 *
 * Reloj inyectado y dobles en vez de Android, mismo patrón que el resto del
 * núcleo: lo que acá se prueba es la coreografía, no `AlarmManager`.
 */
class GestorDiferidasTest {

    private fun zdt(texto: String): ZonedDateTime =
        ZonedDateTime.of(LocalDateTime.parse(texto), ZONA)

    private fun en(texto: String): Reloj = Reloj { zdt(texto) }

    private fun diferida(
        tipo: MarkType = MarkType.ENTRADA,
        desde: String = "2026-11-19T08:00",
        expira: String = "2026-11-19T09:00",
    ) = MarcaDiferida(tipo, zdt(desde), zdt(expira))

    /** Repositorio en memoria al que se le puede ordenar fallar la escritura. */
    private open class RepoFalso(
        var fallarBorrado: Boolean = false,
        var fallarGuardado: Boolean = false,
    ) : DiferidoRepository {
        val datos = linkedMapOf<MarkType, MarcaDiferida>()

        override fun pendiente(tipo: MarkType): MarcaDiferida? = datos[tipo]

        override fun pendientes(): List<MarcaDiferida> = MarkType.entries.mapNotNull { datos[it] }

        override fun guardar(diferida: MarcaDiferida): Boolean {
            if (fallarGuardado) return false
            datos[diferida.tipo] = diferida
            return true
        }

        override fun borrar(tipo: MarkType): Boolean {
            // Si el borrado "no llega a disco", el estado SIGUE ahí: es exactamente
            // lo que hace un commit() fallido, y es lo que vuelve peligroso despachar.
            if (fallarBorrado) return false
            datos.remove(tipo)
            return true
        }
    }

    /** Registra en orden todo lo que [GestorDiferidas] le pidió a Android. */
    private open class EntornoFalso(var despachoLanza: Boolean = false) : EntornoDiferidas {
        val pasos = mutableListOf<String>()
        val finales = mutableListOf<Pair<MarkType, String>>()

        override fun programarExpiracion(diferida: MarcaDiferida) {
            pasos += "armar:${diferida.tipo}@${diferida.expiraEn.toLocalTime()}"
        }

        override fun cancelarExpiracion(tipo: MarkType) {
            pasos += "cancelarAlarma:$tipo"
        }

        override fun despachar(tipo: MarkType) {
            pasos += "despachar:$tipo"
            if (despachoLanza) error("startForegroundService falló")
        }

        override fun registrarFinal(diferida: MarcaDiferida, detalle: String) {
            pasos += "final:${diferida.tipo}"
            finales += diferida.tipo to detalle
        }

        override fun cancelarAvisoDeEspera(tipo: MarkType) {
            pasos += "cancelarAviso:$tipo"
        }
    }

    private fun gestor(
        repo: RepoFalso,
        entorno: EntornoFalso,
        ahora: String,
    ) = GestorDiferidas(repo, entorno, en(ahora))

    // --- diferir: la otra mitad del contrato de disco (Important 3) ---

    @Test
    fun `diferir persiste la espera y la anuncia como espera`() {
        val repo = RepoFalso()
        val gestor = gestor(repo, EntornoFalso(), "2026-11-19T08:47")

        val aviso = gestor.diferir(MarkType.ENTRADA)

        assertTrue(aviso.toString(), aviso is PoliticaDiferida.Aviso.EnEspera)
        assertTrue(aviso.detalle, aviso.detalle.startsWith(PoliticaDiferida.PREFIJO_DIFERIDA))
        assertEquals(zdt("2026-11-19T09:47"), repo.pendiente(MarkType.ENTRADA)?.expiraEn)
    }

    @Test
    fun `si el guardado no llega a disco NO se le promete al usuario una espera`() {
        // La mitad que faltaba: `borrar` ya tenía su regresión, `guardar` no. El
        // contrato es el mismo y por la misma razón — `guardar` devuelve el
        // `commit()`, así que "no lanzó" y "quedó escrito" son cosas distintas. Si la
        // espera no quedó en disco, el proceso muere y la espera se evapora: no habrá
        // ejecución al desbloquear ni alarma de cierre. Prometerla igual deja al
        // usuario esperando una marca que nadie va a hacer, en un canal de importancia
        // baja, hasta que se entere a las 20:00.
        val repo = RepoFalso(fallarGuardado = true)
        val gestor = gestor(repo, EntornoFalso(), "2026-11-19T08:47")

        val aviso = gestor.diferir(MarkType.ENTRADA)

        assertTrue(aviso.toString(), aviso is PoliticaDiferida.Aviso.SinEspera)
        assertEquals(PoliticaDiferida.DETALLE_NO_SE_PUDO_DIFERIR, aviso.detalle)
        assertFalse(aviso.detalle, aviso.detalle.startsWith(PoliticaDiferida.PREFIJO_DIFERIDA))
        assertNull(repo.pendiente(MarkType.ENTRADA))
    }

    @Test
    fun `si el guardado lanza tampoco se promete una espera`() {
        // `commit()` puede lanzar (disco lleno, prefs corruptas) además de devolver
        // false. Los dos desenlaces tienen que leerse igual desde afuera.
        val repo = object : RepoFalso() {
            override fun guardar(diferida: MarcaDiferida): Boolean = error("disco lleno")
        }
        val gestor = gestor(repo, EntornoFalso(), "2026-11-19T08:47")

        val aviso = gestor.diferir(MarkType.ENTRADA)

        assertTrue(aviso.toString(), aviso is PoliticaDiferida.Aviso.SinEspera)
        assertNull(repo.pendiente(MarkType.ENTRADA))
    }

    @Test
    fun `diferir conserva la ventana de una espera que ya estaba pendiente`() {
        // Un desbloqueo corto seguido de un re-bloqueo no puede estirar la espera: la
        // ventana la fija el primer diferimiento (ver PoliticaDiferida.diferir).
        val repo = RepoFalso().apply { datos[MarkType.ENTRADA] = diferida() }
        val gestor = gestor(repo, EntornoFalso(), "2026-11-19T08:47")

        val aviso = gestor.diferir(MarkType.ENTRADA)

        assertTrue(aviso.toString(), aviso is PoliticaDiferida.Aviso.EnEspera)
        assertEquals(zdt("2026-11-19T09:00"), repo.pendiente(MarkType.ENTRADA)?.expiraEn)
    }

    // --- desbloqueo: camino feliz ---

    @Test
    fun `desbloquear dentro de la ventana despacha la marca`() {
        val repo = RepoFalso().apply { datos[MarkType.ENTRADA] = diferida() }
        val entorno = EntornoFalso()

        gestor(repo, entorno, "2026-11-19T08:30").alDesbloquear()

        assertTrue(entorno.pasos.toString(), entorno.pasos.contains("despachar:ENTRADA"))
        assertTrue(entorno.finales.isEmpty())
    }

    @Test
    fun `la diferida se consume ANTES de despachar`() {
        // El orden ES la propiedad: `ACTION_USER_PRESENT` puede llegar dos veces, y
        // si el borrado ocurriera después del despacho, dos entregas producirían dos
        // ejecuciones y, con suerte de milisegundos, dos taps.
        val repo = RepoFalso().apply { datos[MarkType.ENTRADA] = diferida() }
        val entorno = object : EntornoFalso() {
            var habiaAlDespachar: MarcaDiferida? = null
            override fun despachar(tipo: MarkType) {
                habiaAlDespachar = repo.pendiente(tipo)
                super.despachar(tipo)
            }
        }

        gestor(repo, entorno, "2026-11-19T08:30").alDesbloquear()

        assertTrue(entorno.pasos.contains("despachar:ENTRADA"))
        assertNull("la diferida seguía pendiente al despachar", entorno.habiaAlDespachar)
    }

    @Test
    fun `un segundo desbloqueo no vuelve a despachar`() {
        val repo = RepoFalso().apply { datos[MarkType.ENTRADA] = diferida() }
        val entorno = EntornoFalso()
        val gestor = gestor(repo, entorno, "2026-11-19T08:30")

        gestor.alDesbloquear()
        gestor.alDesbloquear()

        assertEquals(1, entorno.pasos.count { it == "despachar:ENTRADA" })
    }

    // --- Important 3: el contrato de consumir ---

    @Test
    fun `si el borrado no llega a disco NO se despacha nada`() {
        // Regresión directa de la ronda 1: `borrar` descartaba el Boolean de
        // commit(), así que `consumir` devolvía true siempre. Con el borrado
        // fallando, la diferida sigue viva en disco: despacharla ahora y de nuevo al
        // próximo desbloqueo son dos taps de la misma marca.
        val repo = RepoFalso(fallarBorrado = true).apply { datos[MarkType.ENTRADA] = diferida() }
        val entorno = EntornoFalso()

        gestor(repo, entorno, "2026-11-19T08:30").alDesbloquear()

        assertTrue(entorno.pasos.toString(), entorno.pasos.none { it.startsWith("despachar") })
        // Y no queda en silencio: la diferida sigue pendiente, con su alarma de
        // cierre todavía armada, así que la ventana se anunciará igual al vencer.
        assertNotNull(repo.pendiente(MarkType.ENTRADA))
    }

    @Test
    fun `si el borrado no llega a disco tampoco se escribe la fila final de una vencida`() {
        val repo = RepoFalso(fallarBorrado = true).apply { datos[MarkType.ENTRADA] = diferida() }
        val entorno = EntornoFalso()

        gestor(repo, entorno, "2026-11-19T10:00").alExpirar(MarkType.ENTRADA)

        assertTrue(entorno.finales.isEmpty())
        assertNotNull(repo.pendiente(MarkType.ENTRADA))
    }

    // --- el aviso de espera no puede quedar colgado ---

    @Test
    fun `al despachar se baja el aviso de en espera`() {
        val repo = RepoFalso().apply { datos[MarkType.ENTRADA] = diferida() }
        val entorno = EntornoFalso()

        gestor(repo, entorno, "2026-11-19T08:30").alDesbloquear()

        assertTrue(entorno.pasos.toString(), entorno.pasos.contains("cancelarAviso:ENTRADA"))
    }

    @Test
    fun `al vencer se baja el aviso de en espera`() {
        // Si no, "Entrada: en espera hasta desbloquear" queda en la barra al lado de
        // "Entrada: no se pudo marcar": dos estados contradictorios de la misma marca.
        val repo = RepoFalso().apply { datos[MarkType.ENTRADA] = diferida() }
        val entorno = EntornoFalso()

        gestor(repo, entorno, "2026-11-19T09:00").alExpirar(MarkType.ENTRADA)

        assertTrue(entorno.pasos.toString(), entorno.pasos.contains("cancelarAviso:ENTRADA"))
    }

    // --- ventana vencida ---

    @Test
    fun `desbloquear despues de la ventana escribe la fila final y no despacha`() {
        val repo = RepoFalso().apply { datos[MarkType.ENTRADA] = diferida() }
        val entorno = EntornoFalso()

        gestor(repo, entorno, "2026-11-19T20:00").alDesbloquear()

        assertTrue(entorno.pasos.none { it.startsWith("despachar") })
        assertEquals(1, entorno.finales.size)
        assertEquals(MarkType.ENTRADA, entorno.finales.single().first)
        assertNull(repo.pendiente(MarkType.ENTRADA))
    }

    @Test
    fun `la alarma de expiracion sin desbloqueo escribe la fila final`() {
        val repo = RepoFalso().apply { datos[MarkType.ENTRADA] = diferida() }
        val entorno = EntornoFalso()

        gestor(repo, entorno, "2026-11-19T09:00").alExpirar(MarkType.ENTRADA)

        assertEquals(1, entorno.finales.size)
        assertTrue(entorno.finales.single().second.contains("Entrada"))
        // Y la fila final NO puede llevar el prefijo de diferida: ya no hay espera.
        assertTrue(!entorno.finales.single().second.startsWith(PoliticaDiferida.PREFIJO_DIFERIDA))
    }

    @Test
    fun `la alarma de expiracion que llega antes de tiempo rearma en vez de cerrar`() {
        val repo = RepoFalso().apply { datos[MarkType.ENTRADA] = diferida() }
        val entorno = EntornoFalso()

        gestor(repo, entorno, "2026-11-19T08:30").alExpirar(MarkType.ENTRADA)

        assertTrue(entorno.finales.isEmpty())
        assertTrue(entorno.pasos.any { it.startsWith("armar:ENTRADA") })
        assertNotNull(repo.pendiente(MarkType.ENTRADA))
    }

    // --- nada pendiente ---

    @Test
    fun `sin nada pendiente el desbloqueo no hace nada`() {
        val entorno = EntornoFalso()
        gestor(RepoFalso(), entorno, "2026-11-19T08:30").alDesbloquear()
        assertTrue(entorno.pasos.toString(), entorno.pasos.isEmpty())
    }

    @Test
    fun `sin nada pendiente la alarma de expiracion no hace nada`() {
        val entorno = EntornoFalso()
        gestor(RepoFalso(), entorno, "2026-11-19T09:00").alExpirar(MarkType.ENTRADA)
        assertTrue(entorno.pasos.toString(), entorno.pasos.isEmpty())
    }

    // --- el despacho que falla no puede ser silencioso ---

    @Test
    fun `si el despacho lanza se escribe igual la fila final`() {
        // La diferida ya se consumió y su alarma de cierre ya se canceló: si esto no
        // registrara nada, la marca desaparecería sin dejar rastro.
        val repo = RepoFalso().apply { datos[MarkType.ENTRADA] = diferida() }
        val entorno = EntornoFalso(despachoLanza = true)

        gestor(repo, entorno, "2026-11-19T08:30").alDesbloquear()

        assertEquals(1, entorno.finales.size)
        assertTrue(entorno.finales.single().second.contains("Verifica manualmente en Buk"))
    }

    // --- ambos tipos ---

    @Test
    fun `el desbloqueo procesa entrada y salida, y una no bloquea a la otra`() {
        val repo = RepoFalso().apply {
            datos[MarkType.ENTRADA] = diferida(MarkType.ENTRADA)
            datos[MarkType.SALIDA] = diferida(MarkType.SALIDA, "2026-11-19T08:30", "2026-11-19T09:30")
        }
        val entorno = EntornoFalso()

        gestor(repo, entorno, "2026-11-19T08:45").alDesbloquear()

        assertTrue(entorno.pasos.contains("despachar:ENTRADA"))
        assertTrue(entorno.pasos.contains("despachar:SALIDA"))
    }

    @Test
    fun `un tipo que lanza al despachar no impide procesar el otro`() {
        val repo = RepoFalso().apply {
            datos[MarkType.ENTRADA] = diferida(MarkType.ENTRADA)
            datos[MarkType.SALIDA] = diferida(MarkType.SALIDA, "2026-11-19T08:30", "2026-11-19T09:30")
        }
        val entorno = object : EntornoFalso() {
            override fun despachar(tipo: MarkType) {
                pasos += "despachar:$tipo"
                if (tipo == MarkType.ENTRADA) throw OutOfMemoryError("fallo duro")
            }
        }

        gestor(repo, entorno, "2026-11-19T08:45").alDesbloquear()

        assertTrue(entorno.pasos.toString(), entorno.pasos.contains("despachar:SALIDA"))
    }

    // --- rearme ---

    @Test
    fun `rearmar arma la alarma de cierre de todas las pendientes`() {
        // Lo que cubre: cancelarTodo() barre el espacio de expiración, así que toda
        // ejecución (y el arranque, y un cambio de opciones) deja sin cierre a las
        // ventanas vigentes. Se rearman TODAS, no solo la recién creada: la entrada
        // puede estar esperando cuando dispara la salida.
        val repo = RepoFalso().apply {
            datos[MarkType.ENTRADA] = diferida(MarkType.ENTRADA)
            datos[MarkType.SALIDA] = diferida(MarkType.SALIDA, "2026-11-19T18:00", "2026-11-19T19:00")
        }
        val entorno = EntornoFalso()

        gestor(repo, entorno, "2026-11-19T18:05").rearmarExpiraciones()

        assertEquals(
            listOf("armar:ENTRADA@09:00", "armar:SALIDA@19:00"),
            entorno.pasos,
        )
    }

    @Test
    fun `rearmar sin nada pendiente no arma nada`() {
        val entorno = EntornoFalso()
        gestor(RepoFalso(), entorno, "2026-11-19T08:30").rearmarExpiraciones()
        assertTrue(entorno.pasos.isEmpty())
    }
}
