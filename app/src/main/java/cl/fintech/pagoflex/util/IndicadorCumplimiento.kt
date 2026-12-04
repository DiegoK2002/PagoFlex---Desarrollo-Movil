package cl.fintech.pagoflex.util

import cl.fintech.pagoflex.data.remote.PagoRemoto
import cl.fintech.pagoflex.model.Compromiso
import java.time.LocalDate

// Una obligación representa un pago único o una cuota real del servidor.
data class ObligacionCumplimiento(
    val compromiso: Compromiso,
    val numeroCuota: Int?,
    val fechaVencimiento: LocalDate,
    val pago: PagoRemoto?
) {
    val fechaPago: LocalDate?
        get() = pago?.let { LocalDate.parse(it.fechaPago) }
    val aTiempo: Boolean
        get() = fechaPago?.let { !it.isAfter(fechaVencimiento) } == true
}

data class IndicadorCumplimiento(
    val evaluados: Int,
    val pagadosATiempo: Int,
    val datosDisponibles: Boolean = true
) {
    val porcentaje: Double?
        get() = if (datosDisponibles && evaluados > 0) {
            pagadosATiempo * 100.0 / evaluados
        } else null

    val categoria: String?
        get() = porcentaje?.let { valor ->
            when {
                evaluados < 3 -> "Resultado provisional"
                valor >= 95.0 -> "Ejemplar"
                valor >= 80.0 -> "Al día"
                else -> "En camino"
            }
        }
}

fun calcularIndicadorCumplimiento(
    obligaciones: List<ObligacionCumplimiento>,
    hoy: LocalDate = LocalDate.now()
): IndicadorCumplimiento {
    val inicio = hoy.minusMonths(12)
    val evaluadas = obligaciones.filter { obligacion ->
        val fecha = obligacion.fechaVencimiento
        val pago = obligacion.fechaPago
        val vencidaEnPeriodo = fecha.isBefore(hoy) && !fecha.isBefore(inicio)
        val pagadaEnPeriodo = pago != null && !pago.isBefore(inicio) && !pago.isAfter(hoy)
        vencidaEnPeriodo || pagadaEnPeriodo
    }
    return IndicadorCumplimiento(
        evaluados = evaluadas.size,
        pagadosATiempo = evaluadas.count { it.aTiempo }
    )
}
