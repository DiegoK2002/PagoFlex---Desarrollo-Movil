package cl.fintech.pagoflex.util

import cl.fintech.pagoflex.data.remote.CuotaRemota
import cl.fintech.pagoflex.model.Compromiso
import cl.fintech.pagoflex.model.EstadoCompromiso
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

data class ResumenCompromisos(
    val totalPorPagarMes: BigDecimal,
    val proximoVencimiento: LocalDate?,
    val cantidadVencidos: Int,
    val datosCuotasIncompletos: Boolean = false
)

fun calcularResumenCompromisos(
    compromisos: List<Compromiso>,
    importeDe: (Compromiso) -> Int,
    hoy: LocalDate = LocalDate.now(),
    cuotasPendientes: Map<String, CuotaRemota> = emptyMap(),
    cuotasDelMes: Map<String, BigDecimal> = emptyMap(),
    datosCuotasIncompletos: Boolean = false
): ResumenCompromisos {

    val activos = compromisos.filter {
        it.estado == EstadoCompromiso.PENDIENTE ||
            it.estado == EstadoCompromiso.VENCIDO
    }

    val mesActual = YearMonth.from(hoy)

    fun esPlan(compromiso: Compromiso): Boolean =
        (compromiso.totalCuotas ?: 1) > 1

    fun fechaReal(compromiso: Compromiso): LocalDate? =
        if (esPlan(compromiso)) {
            cuotasPendientes[compromiso.folio]
                ?.fechaVencimientoLocal()
        } else {
            compromiso.fechaVencimiento
        }

    val totalMes = activos.fold(BigDecimal.ZERO) { total, compromiso ->

        val importe = if (esPlan(compromiso)) {
            cuotasDelMes[compromiso.folio] ?: BigDecimal.ZERO
        } else if (
            YearMonth.from(compromiso.fechaVencimiento) == mesActual
        ) {
            BigDecimal.valueOf(importeDe(compromiso).toLong())
        } else {
            BigDecimal.ZERO
        }

        total.add(importe)
    }

    val fechas = activos.mapNotNull { fechaReal(it) }

    val proximo = fechas
        .filter { !it.isBefore(hoy) }
        .minOrNull()

    val vencidos = fechas.count { it.isBefore(hoy) }

    val faltanDatos = datosCuotasIncompletos ||
        activos.any { esPlan(it) && fechaReal(it) == null }

    return ResumenCompromisos(
        totalPorPagarMes = totalMes,
        proximoVencimiento = proximo,
        cantidadVencidos = vencidos,
        datosCuotasIncompletos = faltanDatos
    )
}