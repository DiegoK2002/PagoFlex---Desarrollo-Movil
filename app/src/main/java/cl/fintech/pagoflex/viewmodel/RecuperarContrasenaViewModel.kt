
package cl.fintech.pagoflex.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.fintech.pagoflex.data.remote.UsuariosRepository
import cl.fintech.pagoflex.model.RecuperarContrasenaUiState
import cl.fintech.pagoflex.util.ErroresApi
import cl.fintech.pagoflex.util.Validaciones
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

class RecuperarContrasenaViewModel(
    private val repositorio: UsuariosRepository = UsuariosRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(RecuperarContrasenaUiState())
    val uiState: StateFlow<RecuperarContrasenaUiState> = _uiState.asStateFlow()

    fun onCorreoCambia(valor: String) {
        _uiState.update {
            it.copy(
                correo = valor.trim(),
                codigo = "",
                codigoSolicitado = false,
                errorCorreo = null,
                errorCodigo = null,
                errorGeneral = null
            )
        }
    }

    fun onRutNumeroCambia(valor: String) {
        _uiState.update {
            it.copy(
                rutNumero = valor.filter { c -> c.isDigit() }.take(8),
                codigo = "",
                codigoSolicitado = false,
                errorRut = null,
                errorCodigo = null,
                errorGeneral = null
            )
        }
    }

    fun onRutDvCambia(valor: String) {
        _uiState.update {
            it.copy(
                rutDv = valor.filter { c ->
                    c.isDigit() || c.uppercaseChar() == 'K'
                }.take(1).uppercase(),
                codigo = "",
                codigoSolicitado = false,
                errorRut = null,
                errorCodigo = null,
                errorGeneral = null
            )
        }
    }

    fun onCodigoCambia(valor: String) {
        _uiState.update {
            it.copy(
                codigo = valor.filter { c -> c.isDigit() }.take(6),
                errorCodigo = null,
                errorGeneral = null
            )
        }
    }

    fun onContrasenaCambia(valor: String) {
        _uiState.update {
            it.copy(
                contrasenaNueva = valor,
                errorContrasena = null,
                errorGeneral = null
            )
        }
    }

    fun onRepetirCambia(valor: String) {
        _uiState.update {
            it.copy(
                repetirContrasena = valor,
                errorRepetir = null,
                errorGeneral = null
            )
        }
    }

    fun onAlternarContrasena() {
        _uiState.update {
            it.copy(contrasenaVisible = !it.contrasenaVisible)
        }
    }

    fun onAlternarRepetir() {
        _uiState.update {
            it.copy(repetirVisible = !it.repetirVisible)
        }
    }

    private fun validarIdentidad(): Boolean {
        val estado = _uiState.value

        val errorCorreo = Validaciones.validarCorreo(estado.correo)
        val errorRut = Validaciones.validarRut(
            estado.rutNumero,
            estado.rutDv
        )

        _uiState.update {
            it.copy(
                errorCorreo = errorCorreo,
                errorRut = errorRut,
                errorGeneral = null
            )
        }

        return errorCorreo == null && errorRut == null
    }

    private fun validarConfirmacion(): Boolean {
        val estado = _uiState.value

        val errorCodigo = if (estado.codigo.length != 6) {
            "El código debe contener 6 dígitos."
        } else {
            null
        }

        val errorContrasena = Validaciones.validarContrasena(
            contrasena = estado.contrasenaNueva,
            correo = estado.correo
        )

        val errorRepetir = Validaciones.validarRepeticion(
            estado.contrasenaNueva,
            estado.repetirContrasena
        )

        _uiState.update {
            it.copy(
                errorCodigo = errorCodigo,
                errorContrasena = errorContrasena,
                errorRepetir = errorRepetir,
                errorGeneral = null
            )
        }

        return listOf(
            errorCodigo,
            errorContrasena,
            errorRepetir
        ).all { it == null }
    }

    fun onSolicitarCodigo() {
        if (_uiState.value.enviando ||
            _uiState.value.codigoSolicitado ||
            !validarIdentidad()
        ) {
            return
        }

        val estado = _uiState.value
        val rut = Validaciones.formatearRut(
            estado.rutNumero,
            estado.rutDv
        )

        _uiState.update {
            it.copy(enviando = true, errorGeneral = null)
        }

        viewModelScope.launch {
            try {
                repositorio.solicitarCodigoRecuperacion(
                    correo = estado.correo,
                    rut = rut
                )

                _uiState.update {
                    it.copy(
                        codigoSolicitado = true,
                        codigo = "",
                        errorCodigo = null
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: HttpException) {
                val mensaje = when (error.code()) {
                    429 -> "Demasiadas solicitudes. Intenta más tarde."
                    503 -> "El servicio de usuarios no está disponible."
                    else -> "No se pudo solicitar el código de recuperación."
                }

                _uiState.update {
                    it.copy(errorGeneral = mensaje)
                }
            } catch (error: IOException) {
                _uiState.update {
                    it.copy(
                        errorGeneral = "No hay conexión con el servidor."
                    )
                }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        errorGeneral = "Ocurrió un error al solicitar el código."
                    )
                }
            } finally {
                _uiState.update {
                    it.copy(enviando = false)
                }
            }
        }
    }

    fun onConfirmarRecuperacion() {
        if (_uiState.value.enviando ||
            !_uiState.value.codigoSolicitado ||
            !validarConfirmacion()
        ) {
            return
        }

        val estado = _uiState.value
        val rut = Validaciones.formatearRut(
            estado.rutNumero,
            estado.rutDv
        )

        _uiState.update {
            it.copy(enviando = true, errorGeneral = null)
        }

        viewModelScope.launch {
            try {
                repositorio.confirmarRecuperacion(
                    correo = estado.correo,
                    rut = rut,
                    codigo = estado.codigo,
                    contrasenaNueva = estado.contrasenaNueva
                )

                _uiState.update {
                    it.copy(
                        recuperada = true,
                        codigo = "",
                        contrasenaNueva = "",
                        repetirContrasena = ""
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: HttpException) {
                val mensaje = when (error.code()) {
                    400 -> "Código inválido, vencido o datos incorrectos."
                    503 -> "El servicio de usuarios no está disponible."
                    else -> "No se pudo restablecer la contraseña."
                }

                _uiState.update {
                    it.copy(errorGeneral = mensaje)
                }
            } catch (error: IOException) {
                _uiState.update {
                    it.copy(
                        errorGeneral = "No hay conexión con el servidor."
                    )
                }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        errorGeneral = "Ocurrió un error al restablecer la contraseña."
                    )
                }
            } finally {
                _uiState.update {
                    it.copy(enviando = false)
                }
            }
        }
    }

    fun onRecuperar() {
        if (_uiState.value.codigoSolicitado) {
            onConfirmarRecuperacion()
        } else {
            onSolicitarCodigo()
        }
    }
}
