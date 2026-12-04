package cl.fintech.pagoflex.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cl.fintech.pagoflex.data.remote.ApiClient
import cl.fintech.pagoflex.data.remote.CompromisosRepository
import cl.fintech.pagoflex.data.remote.CuotaRemota
import cl.fintech.pagoflex.data.remote.PagosRepository
import cl.fintech.pagoflex.data.remote.PagoRemoto
import cl.fintech.pagoflex.util.ObligacionCumplimiento
import cl.fintech.pagoflex.data.remote.aCompromiso
import cl.fintech.pagoflex.model.Compromiso
import cl.fintech.pagoflex.model.EstadoCompromiso
import cl.fintech.pagoflex.model.MotivoNoPago
import cl.fintech.pagoflex.model.Pago
import cl.fintech.pagoflex.util.IndicadorCumplimiento
import cl.fintech.pagoflex.util.Reconocimiento
import cl.fintech.pagoflex.util.calcularIndicadorCumplimiento
import cl.fintech.pagoflex.util.calcularReconocimientosPorPagos
import cl.fintech.pagoflex.util.ResumenCompromisos
import cl.fintech.pagoflex.util.calcularDiasDeAtraso
import cl.fintech.pagoflex.util.calcularResumenCompromisos
import cl.fintech.pagoflex.util.compromisoAnterior
import cl.fintech.pagoflex.util.motivoNoPagable
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CompromisosViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val repositorio = CompromisosRepository()
    private val pagosRepositorio = PagosRepository()
    private val empresasApi = ApiClient.empresasApi
    private var nombresEmpresas: Map<String, String> = emptyMap()

    private var idUsuario: Long = 0L

    private var trabajoCarga: Job? = null

    private val hoy: LocalDate
        get() = LocalDate.now()

    private val _compromisos =
        MutableStateFlow<List<Compromiso>>(emptyList())

    val compromisos: StateFlow<List<Compromiso>> =
        _compromisos.asStateFlow()


    private val _cuotasPendientes =
        MutableStateFlow<Map<String, CuotaRemota>>(emptyMap())

    val cuotasPendientes: StateFlow<Map<String, CuotaRemota>> =
        _cuotasPendientes.asStateFlow()


    suspend fun consultarSiguienteCuotaPendiente(
        idCompromiso: Long,
        totalCuotas: Int
    ): CuotaRemota? {
        return repositorio.consultarSiguienteCuotaPendiente(
            idCompromiso = idCompromiso,
            totalCuotas = totalCuotas
        )
    }


    private val _resumenCompromisos = MutableStateFlow(
        ResumenCompromisos(
            totalPorPagarMes = java.math.BigDecimal.ZERO,
            proximoVencimiento = null,
            cantidadVencidos = 0
        )
    )

    val resumenCompromisos: StateFlow<ResumenCompromisos> =
        _resumenCompromisos.asStateFlow()

    private val _pagos =
        MutableStateFlow<List<Pago>>(emptyList())

    val pagos: StateFlow<List<Pago>> =
        _pagos.asStateFlow()

    private val _indicadorCumplimiento =
        MutableStateFlow(IndicadorCumplimiento(0, 0, false))

    val indicadorCumplimiento: StateFlow<IndicadorCumplimiento> =
        _indicadorCumplimiento.asStateFlow()

    private val _reconocimientos =
        MutableStateFlow<List<Reconocimiento>>(emptyList())

    val reconocimientos: StateFlow<List<Reconocimiento>> =
        _reconocimientos.asStateFlow()

    private val _cargando = MutableStateFlow(false)

    val cargando: StateFlow<Boolean> =
        _cargando.asStateFlow()

    private val _errorCarga = MutableStateFlow<String?>(null)

    val errorCarga: StateFlow<String?> =
        _errorCarga.asStateFlow()

    fun cargar(idUsuario: Long) {
        if (idUsuario <= 0L) {
            limpiar()
            return
        }

        this.idUsuario = idUsuario
        recargar()
    }

    private fun reiniciarDatos() {
        _compromisos.value = emptyList()
        _cuotasPendientes.value = emptyMap()
        _pagos.value = emptyList()
        _indicadorCumplimiento.value =
            IndicadorCumplimiento(0, 0, false)
        _reconocimientos.value = emptyList()
        _resumenCompromisos.value = ResumenCompromisos(
            totalPorPagarMes = java.math.BigDecimal.ZERO,
            proximoVencimiento = null,
            cantidadVencidos = 0
        )
    }

    fun limpiar() {
        trabajoCarga?.cancel()
        trabajoCarga = null
        idUsuario = 0L
        nombresEmpresas = emptyMap()
        reiniciarDatos()
        _cargando.value = false
        _errorCarga.value = null
    }

    private fun recargar() {
        trabajoCarga?.cancel()
        reiniciarDatos()
        _cargando.value = true
        _errorCarga.value = null

        val usuarioSolicitado = idUsuario

        trabajoCarga = viewModelScope.launch {
            try {
                val resultado = repositorio
                    .listarPorUsuario(usuarioSolicitado)
                    .map { it.aCompromiso() }

                val pagosConfirmados = try {
                    pagosRepositorio.listarPorUsuario(usuarioSolicitado)
                        .filter {
                            it.activo && it.idUsuario == usuarioSolicitado &&
                                it.estadoSincronizacion.equals("CONFIRMADO", ignoreCase = true)
                        }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    null
                }

                val empresas = try {
                    empresasApi.listarTodas()
                        .filter { it.idEmpresa > 0L && it.nombre.isNotBlank() }
                        .associate { it.idEmpresa.toString() to it.nombre.trim() }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    emptyMap()
                }

                if (idUsuario != usuarioSolicitado) {
                    return@launch
                }

                nombresEmpresas = empresas


                val cuotasDelMes = mutableMapOf<String, java.math.BigDecimal>()
                val mesActual = java.time.YearMonth.from(hoy)
                val planes = resultado.filter {
                    (it.totalCuotas ?: 1) > 1 &&
                        it.estado != EstadoCompromiso.ANULADO &&
                        it.estado != EstadoCompromiso.EN_REVISION
                }
                // Una consulta por usuario y recarga; no por cuota.
                val cuotasPorCompromiso = try {
                    if (planes.isEmpty()) {
                        emptyMap<Long, List<CuotaRemota>>()
                    } else {
                        repositorio.listarCuotasPorUsuario(usuarioSolicitado)
                            .groupBy { it.idCompromiso }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    emptyMap<Long, List<CuotaRemota>>()
                }
                if (idUsuario != usuarioSolicitado) return@launch

                val cuotasValidadas = mutableMapOf<Long, List<CuotaRemota>>()
                val siguientes = mutableMapOf<String, CuotaRemota>()
                var datosCuotasIncompletos = false

                for (compromiso in planes) {
                    val activo = compromiso.estado == EstadoCompromiso.PENDIENTE ||
                        compromiso.estado == EstadoCompromiso.VENCIDO
                    try {
                        val id = compromiso.folio.removePrefix("REM-").toLong()
                        val total = compromiso.totalCuotas ?: 1
                        val cuotas = cuotasPorCompromiso[id].orEmpty().sortedBy { it.numeroCuota }
                        require(cuotas.map { it.numeroCuota } == (1..total).toList())
                        require(cuotas.all {
                            it.monto.signum() > 0 && it.fechaVencimientoLocal() != null &&
                                it.estado.uppercase() in setOf("PAGADO", "PENDIENTE")
                        })
                        val pendientes = cuotas.filter { it.estado.equals("PENDIENTE", true) }
                        if (activo) {
                            val siguiente = requireNotNull(pendientes.firstOrNull())
                            siguientes[compromiso.folio] = siguiente
                            cuotasDelMes[compromiso.folio] = pendientes
                                .filter {
                                    java.time.YearMonth.from(requireNotNull(it.fechaVencimientoLocal())) == mesActual
                                }
                                .fold(java.math.BigDecimal.ZERO) { suma, cuota -> suma.add(cuota.monto) }
                        }
                        if (compromiso.estado == EstadoCompromiso.PAGADO) {
                            require(pendientes.isEmpty())
                        }
                        cuotasValidadas[id] = cuotas
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        if (activo) datosCuotasIncompletos = true
                    }
                }
                _cuotasPendientes.value = siguientes.toMap()

                _compromisos.value = resultado.map { compromiso ->

                    val esPlanActivo =
                        (compromiso.totalCuotas ?: 1) > 1 &&
                            (
                                compromiso.estado == EstadoCompromiso.PENDIENTE ||
                                compromiso.estado == EstadoCompromiso.VENCIDO
                            )

                    if (esPlanActivo) {
                        val fechaCuota = siguientes[compromiso.folio]
                            ?.fechaVencimientoLocal()

                        if (fechaCuota != null) {
                            compromiso.copy(
                                estado = if (fechaCuota.isBefore(hoy)) {
                                    EstadoCompromiso.VENCIDO
                                } else {
                                    EstadoCompromiso.PENDIENTE
                                }
                            )
                        } else {
                            compromiso
                        }
                    } else {
                        compromiso
                    }
                }

                _resumenCompromisos.value =
                    calcularResumenCompromisos(
                        compromisos = resultado,
                        importeDe = ::importeDe,
                        hoy = hoy,
                        cuotasPendientes = _cuotasPendientes.value,
                        cuotasDelMes = cuotasDelMes,
                        datosCuotasIncompletos = datosCuotasIncompletos
                    )

                if (pagosConfirmados != null) {
                    try {
                        val obligaciones = obtenerObligacionesCumplimiento(
                            resultado, pagosConfirmados, cuotasValidadas
                        )
                        if (idUsuario != usuarioSolicitado) return@launch
                        _pagos.value = obligaciones.mapNotNull { obligacion ->
                            val remoto = obligacion.pago ?: return@mapNotNull null
                            val compromiso = obligacion.compromiso
                            Pago(
                                numeroComprobante = remoto.referenciaComprobante
                                    ?.takeIf { it.isNotBlank() } ?: "Pago ${remoto.idPago}",
                                folioCompromiso = compromiso.folio,
                                idUsuario = remoto.idUsuario,
                                codigoEmpresa = compromiso.codigoEmpresa,
                                concepto = compromiso.concepto,
                                fechaHora = requireNotNull(obligacion.fechaPago).atStartOfDay(),
                                montoPagado = remoto.monto.toInt(),
                                canal = remoto.metodoPago,
                                aTiempo = obligacion.aTiempo,
                                medioPago = remoto.metodoPago
                            )
                        }
                        _reconocimientos.value = calcularReconocimientosPorPagos(obligaciones, hoy)
                        _indicadorCumplimiento.value = calcularIndicadorCumplimiento(obligaciones, hoy)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        // No presentar porcentajes parciales si faltan datos.
                        _pagos.value = emptyList()
                        _reconocimientos.value = emptyList()
                        _indicadorCumplimiento.value = IndicadorCumplimiento(0, 0, false)
                    }
                }

            } catch (error: CancellationException) {
                throw error

            } catch (error: Exception) {
                if (idUsuario == usuarioSolicitado) {
                    reiniciarDatos()
                    _errorCarga.value =
                        "No se pudieron cargar los compromisos desde el servidor."
                }

            } finally {
                if (idUsuario == usuarioSolicitado) {
                    _cargando.value = false
                }
            }
        }
    }

    private fun obtenerObligacionesCumplimiento(
        compromisos: List<Compromiso>,
        pagos: List<PagoRemoto>,
        cuotasPorCompromiso: Map<Long, List<CuotaRemota>>
    ): List<ObligacionCumplimiento> {
        val pagosPorCompromiso = pagos.groupBy { it.idCompromiso }
        val obligaciones = mutableListOf<ObligacionCumplimiento>()
        for (compromiso in compromisos) {
            if (compromiso.estado == EstadoCompromiso.ANULADO ||
                compromiso.estado == EstadoCompromiso.EN_REVISION) continue
            val id = compromiso.folio.removePrefix("REM-").toLong()
            val total = compromiso.totalCuotas ?: 1
            val candidatos = pagosPorCompromiso[id].orEmpty()
                .filter { it.idUsuario == compromiso.idUsuario }
            if (total <= 1) {
                val pago = candidatos.filter { it.numeroCuota == null || it.numeroCuota == 1 }
                    .minWithOrNull(compareBy<PagoRemoto> { LocalDate.parse(it.fechaPago) }
                        .thenBy { it.idPago })
                require(compromiso.estado != EstadoCompromiso.PAGADO || pago != null)
                obligaciones.add(ObligacionCumplimiento(
                    compromiso, null, compromiso.fechaVencimiento, pago
                ))
            } else {
                for (numero in 1..total) {
                    val cuota = requireNotNull(cuotasPorCompromiso[id]?.getOrNull(numero - 1))
                    require(cuota.idCompromiso == id && cuota.numeroCuota == numero)
                    val vencimiento = requireNotNull(cuota.fechaVencimientoLocal())
                    val pago = when (cuota.estado.uppercase()) {
                        "PAGADO" -> requireNotNull(candidatos.singleOrNull {
                            it.numeroCuota == numero && it.idPago == cuota.idPagoConfirmado
                        })
                        "PENDIENTE" -> {
                            require(candidatos.none { it.numeroCuota == numero })
                            null
                        }
                        else -> error("Estado de cuota desconocido")
                    }
                    obligaciones.add(ObligacionCumplimiento(compromiso, numero, vencimiento, pago))
                }
            }
        }
        return obligaciones
    }

    fun actualizar() {
        if (idUsuario > 0L) {
            recargar()
        }
    }

    fun nombreEmpresa(codigo: String): String =
        nombresEmpresas[codigo] ?: "Empresa $codigo"

    fun diasDeAtraso(compromiso: Compromiso): Int {
        if ((compromiso.totalCuotas ?: 1) > 1) {

            val fechaCuota = _cuotasPendientes.value[compromiso.folio]
                ?.fechaVencimientoLocal()
                ?: return 0

            return calcularDiasDeAtraso(
                compromiso.copy(fechaVencimiento = fechaCuota),
                hoy
            )
        }

        return calcularDiasDeAtraso(compromiso, hoy)
    }

    fun recargoDe(compromiso: Compromiso): Int = 0

    fun importeDe(compromiso: Compromiso): Int =
        compromiso.monto + recargoDe(compromiso)

    fun anteriorPendiente(
        compromiso: Compromiso
    ): Compromiso? =
        compromisoAnterior(
            compromiso,
            _compromisos.value
        )

    fun motivoDe(
        compromiso: Compromiso
    ): MotivoNoPago? =
        motivoNoPagable(
            compromiso,
            anteriorPendiente(compromiso)
        )

    fun pagar(compromiso: Compromiso): Pago? = null

    fun pagoDe(folio: String): Pago? = null
}
