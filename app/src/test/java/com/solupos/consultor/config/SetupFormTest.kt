package com.solupos.consultor.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupFormTest {
    private fun error(check: FormCheck<*>) = (check as FormCheck.Error).message

    @Test fun datosCompletosDanLaConfiguracion() {
        val ok = SetupForm.store("avitec", " caja1 ", " clave con espacios ") as FormCheck.Ok
        assertEquals("https://avitec.soluticgt.com", ok.value.store.base)
        assertEquals("caja1", ok.value.username)
        assertEquals(" clave con espacios ", ok.value.password)
    }

    @Test fun direccionInvalidaDiceElMotivo() =
        assertTrue(error(SetupForm.store("http://avitec.soluticgt.com", "caja1", "x")).contains("https"))

    @Test fun faltaUsuario() =
        assertEquals("Escriba el usuario del POS", error(SetupForm.store("avitec", "  ", "x")))

    @Test fun faltaContrasena() =
        assertEquals("Escriba la contraseña del POS", error(SetupForm.store("avitec", "caja1", "")))

    @Test fun pinValidoYConfirmado() = assertNull(SetupForm.pinError("4821", "4821"))

    @Test fun pinConFormatoInvalido() {
        assertEquals("El PIN debe tener de 4 a 6 dígitos", SetupForm.pinError("123", "123"))
        assertEquals("El PIN debe tener de 4 a 6 dígitos", SetupForm.pinError("1234567", "1234567"))
    }

    @Test fun pinesDistintos() = assertEquals("Los PIN no coinciden", SetupForm.pinError("4821", "4822"))
}
