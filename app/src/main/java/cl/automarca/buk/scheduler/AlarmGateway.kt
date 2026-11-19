package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarkRequest

interface AlarmGateway {
    fun programar(req: MarkRequest)
    fun cancelarTodo()
}
