package cl.fintech.pagoflex.viewmodel

import cl.fintech.pagoflex.data.remote.UsuariosApi
import cl.fintech.pagoflex.data.remote.UsuariosRepository
import cl.fintech.pagoflex.data.remote.SolicitarCodigoRecuperacionRequest
import cl.fintech.pagoflex.data.remote.ConfirmarRecuperacionRequest
import cl.fintech.pagoflex.util.Validaciones
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecuperarContrasenaViewModelTest {

    private fun crearViewModel(
        api: UsuariosApi = UsuariosApiFalsa()
    ) = RecuperarContrasenaViewModel(
        UsuariosRepository(api = api)
    )

    @Test
    fun filtraElRutYLlevaDigitoVerificadorAMayuscula() {
        val viewModel = crearViewModel()

        viewModel.onRutNumeroCambia("12.345.678-9")
        viewModel.onRutDvCambia("**k7")

        assertEquals("12345678", viewModel.uiState.value.rutNumero)
        assertEquals("K", viewModel.uiState.value.rutDv)
    }

    @Test
    fun rechazaSolicitudConCamposVacios() {
        val viewModel = crearViewModel()

        viewModel.onRecuperar()

        assertNotNull(viewModel.uiState.value.errorCorreo)
        assertNotNull(viewModel.uiState.value.errorRut)
        assertNull(viewModel.uiState.value.errorContrasena)
        assertFalse(viewModel.uiState.value.codigoSolicitado)
        assertFalse(viewModel.uiState.value.enviando)
        assertFalse(viewModel.uiState.value.recuperada)
    }

    @Test
    fun rechazaContrasenasQueNoCoinciden() = runTest {

        Dispatchers.setMain(StandardTestDispatcher(testScheduler))

        try {
            var solicitudes = 0
            var confirmaciones = 0

            val api = object : UsuariosApi by UsuariosApiFalsa() {

                override suspend fun solicitarCodigoRecuperacion(
                    datos: SolicitarCodigoRecuperacionRequest
                ) {
                    solicitudes++
                }

                override suspend fun confirmarRecuperacion(
                    datos: ConfirmarRecuperacionRequest
                ) {
                    confirmaciones++
                }
            }

            val viewModel = crearViewModel(api)

            viewModel.onCorreoCambia("b@b.cl")
            viewModel.onRutNumeroCambia("12345678")
            viewModel.onRutDvCambia(
                Validaciones.calcularDigitoVerificador("12345678").toString()
            )

            viewModel.onSolicitarCodigo()
            advanceUntilIdle()

            assertEquals(1, solicitudes)
            assertTrue(viewModel.uiState.value.codigoSolicitado)

            viewModel.onCodigoCambia("123456")
            viewModel.onContrasenaCambia("ClaveNueva9!")
            viewModel.onRepetirCambia("OtraClave8!")

            viewModel.onConfirmarRecuperacion()
            advanceUntilIdle()

            assertEquals(
                "Las contrase\u00f1as no coinciden",
                viewModel.uiState.value.errorRepetir
            )

            assertFalse(viewModel.uiState.value.enviando)
            assertFalse(viewModel.uiState.value.recuperada)
            assertEquals(0, confirmaciones)

        } finally {
            Dispatchers.resetMain()
        }
    }
}