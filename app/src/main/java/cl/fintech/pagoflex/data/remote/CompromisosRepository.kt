
package cl.fintech.pagoflex.data.remote

class CompromisosRepository(
    private val api: CompromisosApi = ApiClient.compromisosApi
) {

    suspend fun listarPorUsuario(
        idUsuario: Long
    ): List<CompromisoRemoto> {

        require(idUsuario > 0L)

        return api.listarPorUsuario(idUsuario)
            .filter { compromiso ->
                compromiso.idUsuario == idUsuario &&
                        compromiso.activo
            }
            .sortedBy { compromiso ->
                compromiso.fechaVencimiento
            }
    }

    suspend fun listarCuotasPorUsuario(idUsuario: Long): List<CuotaRemota> {
        require(idUsuario > 0L)
        return api.listarCuotasPorUsuario(idUsuario)
    }

    suspend fun consultarCuota(
        idCompromiso: Long,
        numeroCuota: Int
    ): CuotaRemota {

        require(idCompromiso > 0L)
        require(numeroCuota > 0)

        return api.consultarCuota(
            idCompromiso = idCompromiso,
            numeroCuota = numeroCuota
        )
    }

    suspend fun consultarSiguienteCuotaPendiente(
        idCompromiso: Long,
        totalCuotas: Int
    ): CuotaRemota? {

        require(idCompromiso > 0L)
        require(totalCuotas in 2..12)

        for (numero in 1..totalCuotas) {
            val cuota = consultarCuota(
                idCompromiso = idCompromiso,
                numeroCuota = numero
            )

            when (cuota.estado.uppercase()) {
                "PAGADO" -> continue
                "PENDIENTE" -> return cuota
                else -> error("Estado de cuota no reconocido")
            }
        }

        return null
    }

}
