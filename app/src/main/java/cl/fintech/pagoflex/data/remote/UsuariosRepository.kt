package cl.fintech.pagoflex.data.remote

import cl.fintech.pagoflex.model.Usuario

class UsuariosRepository(
    private val api: UsuariosApi = ApiClient.usuariosApi
) {

    suspend fun actualizarPerfil(
        actual: Usuario,
        nombres: String,
        apellidos: String,
        correo: String,
        comuna: String
    ): Usuario {
        require(actual.id > 0L)

        val autorizacionAnterior = CredencialesSesion.obtener()

        val respuesta = api.actualizarUsuario(
            actual.id,
            ActualizarUsuarioRequest(
                nombres = nombres.trim(),
                apellidos = apellidos.trim(),
                correo = correo.trim(),
                comuna = comuna.trim()
            )
        )

        if (actual.correo != respuesta.correo) {
            CredencialesSesion.actualizarCorreo(
                correoAnterior = actual.correo,
                correoNuevo = respuesta.correo,
                autorizacionAnterior = autorizacionAnterior
            )
        }

        return actual.copy(
            nombres = respuesta.nombres,
            apellidos = respuesta.apellidos,
            correo = respuesta.correo,
            comuna = respuesta.comuna
        )
    }

    suspend fun cambiarContrasena(
        idUsuario: Long,
        contrasenaActual: String,
        contrasenaNueva: String
    ) {
        require(idUsuario > 0L)

        api.cambiarContrasena(
            idUsuario,
            CambiarContrasenaRequest(
                contrasenaActual = contrasenaActual,
                contrasenaNueva = contrasenaNueva
            )
        )
    }


    suspend fun activarContrasena(
        contrasenaNueva: String
    ) {
        api.activarContrasena(
            ActivarContrasenaRequest(
                contrasenaNueva = contrasenaNueva
            )
        )
    }



    suspend fun solicitarCodigoRecuperacion(
        correo: String,
        rut: String
    ) {
        api.solicitarCodigoRecuperacion(
            SolicitarCodigoRecuperacionRequest(
                correo = correo.trim(),
                rut = rut.trim()
            )
        )
    }

    suspend fun confirmarRecuperacion(
        correo: String,
        rut: String,
        codigo: String,
        contrasenaNueva: String
    ) {
        api.confirmarRecuperacion(
            ConfirmarRecuperacionRequest(
                correo = correo.trim(),
                rut = rut.trim(),
                codigo = codigo.trim(),
                contrasenaNueva = contrasenaNueva
            )
        )
    }

}
