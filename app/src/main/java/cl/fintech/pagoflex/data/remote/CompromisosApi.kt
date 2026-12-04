package cl.fintech.pagoflex.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import java.math.BigDecimal
import retrofit2.http.PUT
import retrofit2.http.DELETE


data class CompromisoRemoto(
    val idCompromiso: Long,
    val idUsuario: Long,
    val idEmpresa: Long,
    val nombre: String,
    val monto: BigDecimal,
    val fechaVencimiento: String,
    val estado: String,
    val activo: Boolean,
    val totalCuotas: Int? = null
)



data class CrearCompromisoRequest(
    val idUsuario: Long,
    val idEmpresa: Long,
    val nombre: String,
    val monto: BigDecimal,
    val fechaVencimiento: String,
    val totalCuotas: Int = 1
)


data class CuotaRemota(
    val idCompromiso: Long,
    val numeroCuota: Int,
    val monto: BigDecimal,
    val estado: String,
    val idPagoConfirmado: Long? = null,
    val fechaVencimiento: String? = null
) {
    fun fechaVencimientoLocal(): java.time.LocalDate? {
        return fechaVencimiento?.let {
            runCatching {
                java.time.LocalDate.parse(it)
            }.getOrNull()
        }
    }
}


interface CompromisosApi {

    @GET("api/v1/compromisos/usuario/{idUsuario}/cuotas")
    suspend fun listarCuotasPorUsuario(
        @Path("idUsuario") idUsuario: Long
    ): List<CuotaRemota>


    @GET("api/v1/compromisos/{id}/cuotas/{numeroCuota}")
    suspend fun consultarCuota(
        @Path("id") idCompromiso: Long,
        @Path("numeroCuota") numeroCuota: Int
    ): CuotaRemota


    @DELETE("api/v1/compromisos/{id}")
    suspend fun anularCompromiso(
        @Path("id") idCompromiso: Long
    )


    @PUT("api/v1/compromisos/{id}/restaurar")
    suspend fun restaurarCompromiso(
        @Path("id") idCompromiso: Long
    ): CompromisoRemoto


    @PUT("api/v1/compromisos/{id}")
    suspend fun actualizarCompromiso(
        @Path("id") idCompromiso: Long,
        @Body datos: CrearCompromisoRequest
    ): CompromisoRemoto

    @GET("api/v1/compromisos")
    suspend fun listarTodos(): List<CompromisoRemoto>


    @GET("api/v1/compromisos/usuario/{idUsuario}")
    suspend fun listarPorUsuario(
        @Path("idUsuario") idUsuario: Long
    ): List<CompromisoRemoto>

    @POST("api/v1/compromisos")
    suspend fun crearCompromiso(
        @Body datos: CrearCompromisoRequest
    ): CompromisoRemoto
}
