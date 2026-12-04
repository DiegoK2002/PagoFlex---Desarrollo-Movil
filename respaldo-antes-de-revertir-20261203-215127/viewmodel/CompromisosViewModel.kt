package cl.fintech.pagoflex.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cl.fintech.pagoflex.data.remote.ApiClient
import cl.fintech.pagoflex.data.remote.CompromisosRepository
import cl.fintech.pagoflex.data.remote.CuotaRemota
import cl.fintech.pagoflex.data.remote.PagosRepository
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
import cl.fintech.pagoflex.util.compromisoAnterior
import cl.fintech.pagoflex.util.motivoNoPagable
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private data class ConsultaCuotaResultado(
    val folio: String,
    val cuota: CuotaRemota? = null,
    val error: Boolean = false
)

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

    private val _cuotasPendientes = MutableStateFlow<Map<String, CuotaRemota>>(emptyMap())
    val cuotasPendientes: StateFlow<Map<String, CuotaRemota>> =
        _cuotasPendientes.asStateFlow()

    private val _erroresCuotas = MutableStateFlow<Set<String>>(emptySet())
    val erroresCuotas: StateFlow<Set<String>> = _erroresCuotas.asStateFlow()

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
            totalPorPagarMes = 0,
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
        MutableStateFlow(IndicadorCumplimiento(0, 0))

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
        _erroresCuotas.value = emptySet()
        _pagos.value = emptyList()
        _indicadorCumplimiento.value =
            IndicadorCumplimiento(0, 0)
        _reconocimientos.value = emptyList()
        _resumenCompromisos.value = ResumenCompromisos(
            totalPorPagarMes = 0,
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
                    val compromisosPorId = resultado.associateBy {
                        it.folio.removePrefix("REM-").toLongOrNull()
                    }

                    pagosRepositorio.listarPorUsuario(usuarioSolicitado)
                        .filter {
                            it.estadoSincronizacion.equals(
                                "CONFIRMADO",
                                ignoreCase = true
                            )
                        }
                        .mapNotNull { pagoRemoto ->
                            val compromiso = compromisosPorId[pagoRemoto.idCompromiso]
                                ?: return@mapNotNull null
                            val fechaPago = runCatching {
                                LocalDate.parse(pagoRemoto.fechaPago)
                            }.getOrNull() ?: return@mapNotNull null

                            Pago(
                                numeroComprobante = pagoRemoto.referenciaComprobante
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "Pago ${pagoRemoto.idPago}",
                                folioCompromiso = compromiso.folio,
                                idUsuario = pagoRemoto.idUsuario,
                                codigoEmpresa = compromiso.codigoEmpresa,
                                concepto = compromiso.concepto,
                                fechaHora = fechaPago.atStartOfDay(),
                                montoPagado = pagoRemoto.monto.toInt(),
                                canal = pagoRemoto.metodoPago,
                                aTiempo = !fechaPago.isAfter(compromiso.fechaVencimiento),
                                medioPago = pagoRemoto.metodoPago
                            )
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

                // Obtener la próxima cuota de cada plan pendiente sin calcular importes
                // ni fechas en Android. Las consultas simultáneas están limitadas a cuatro.
                val consultasCuotas = coroutineScope {
                    val limite = Semaphore(4)
                    resultado.filter { compromiso ->
                        (compromiso.totalCuotas ?: 1) > 1 &&
                            (compromiso.estado == EstadoCompromiso.PENDIENTE ||
                                compromiso.estado == EstadoCompromiso.VENCIDO)
                    }.map { compromiso ->
                        async {
                            limite.withPermit {
                                try {
                                    val idCompromiso = compromiso.folio
                                        .removePrefix("REM-").toLong()
                                    val cuota = repositorio.consultarSiguienteCuotaPendiente(
                                        idCompromiso,
                                        compromiso.totalCuotas ?: 1
                                    )
                                    ConsultaCuotaResultado(
                                        folio = compromiso.folio,
                                        cuota = cuota,
                                        error = cuota == null
                                    )
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    ConsultaCuotaResultado(
                                        folio = compromiso.folio,
                                        error = true
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }

                if (idUsuario != usuarioSolicitado) {
                    return@launch
                }

                val cuotasPorFolio = consultasCuotas.mapNotNull { consulta ->
                    consulta.cuota?.let { consulta.folio to it }
                }.toMap()
                val erroresPorFolio = consultasCuotas.filter { it.error }
                    .map { it.folio }.toSet()

                nombresEmpresas = empresas
                _cuotasPendientes.value = cuotasPorFolio
                _erroresCuotas.value = erroresPorFolio
                _compromisos.value = resultado

                if (pagosConfirmados != null) {
                    _pagos.value = pagosConfirmados
                    _reconocimientos.value =
                        calcularReconocimientosPorPagos(pagosConfirmados)
                    _indicadorCumplimiento.value =
                        calcularIndicadorCumplimiento(resultado, pagosConfirmados, hoy)
                }

                // El panorama mensual utiliza la cuota correspondiente, no el total
                // del compromiso. Si falta alguna cuota, la UI indicará que el total
                // mensual no está disponible en vez de mostrar una cifra engañosa.
                val activos = resultado.filter {
                    it.estado == EstadoCompromiso.PENDIENTE ||
                        it.estado == EstadoCompromiso.VENCIDO
                }
                fun fechaExigible(compromiso: Compromiso): LocalDate {
                    val texto = cuotasPorFolio[compromiso.folio]?.fechaVencimiento
                    return texto?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                        ?: compromiso.fechaVencimiento
                }
                val mesActual = YearMonth.from(hoy)
                val totalMes = activos.filter { compromiso ->
                    YearMonth.from(fechaExigible(compromiso)) == mesActual &&
                        ((compromiso.totalCuotas ?: 1) <= 1 ||
                            cuotasPorFolio.containsKey(compromiso.folio))
                }.sumOf { compromiso ->
                    val cuota = cuotasPorFolio[compromiso.folio]
                    if (cuota != null) cuota.monto.intValueExact()
                    else importeDe(compromiso)
                }
                _resumenCompromisos.value = ResumenCompromisos(
                    totalPorPagarMes = totalMes,
                    proximoVencimiento = activos.map(::fechaExigible)
                        .filter { !it.isBefore(hoy) }.minOrNull(),
                    cantidadVencidos = activos.count { fechaExigible(it).isBefore(hoy) }
                )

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

    fun actualizar() {
        if (idUsuario > 0L) {
            recargar()
        }
    }

    fun nombreEmpresa(codigo: String): String =
        nombresEmpresas[codigo] ?: "Empresa $codigo"

    fun diasDeAtraso(compromiso: Compromiso): Int =
        calcularDiasDeAtraso(compromiso, hoy)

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
