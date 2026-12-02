package com.luaspets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.luaspets.model.Cita;
import com.luaspets.model.EstadoCita;
import com.luaspets.model.Mascota;
import com.luaspets.model.Notificacion;
import com.luaspets.model.TipoNotificacion;
import com.luaspets.model.Usuario;
import com.luaspets.repository.CitaRepository;
import com.luaspets.repository.MascotaRepository;
import com.luaspets.repository.NotificacionRepository;
import com.luaspets.repository.UsuarioRepository;
import com.luaspets.service.CitaService;

/**
 * Mejoras de reserva: selector de horarios (API de disponibilidad),
 * preseleccion de mascota, y cancelacion / "No asistió" por parte del
 * doctor y del admin.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CitaReservaUxIntegrationTest {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private MascotaRepository mascotaRepository;

    @Autowired
    private CitaRepository citaRepository;

    @Autowired
    private NotificacionRepository notificacionRepository;

    private MockMvc mockMvc;

    private MockMvc mvc() {
        if (mockMvc == null) {
            mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                    .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity())
                    .build();
        }
        return mockMvc;
    }

    private MockHttpSession registrarYLoguearCliente(String email) throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc().perform(post("/registro").with(csrf()).session(session)
                .param("nombre", "Cliente")
                .param("apellido", "DePrueba")
                .param("email", email)
                .param("password", "clave123")
                .param("confirmPassword", "clave123")
                .param("telefono", "987654321"));
        mvc().perform(post("/login").with(csrf()).session(session)
                .param("username", email)
                .param("password", "clave123"));
        return session;
    }

    private MockHttpSession loguearComo(String email, String password) throws Exception {
        if (email.equals("admin@luaspets.com")) {
            return MfaTestSupport.adminLogin(mvc(), webApplicationContext, email, password);
        }
        MockHttpSession session = new MockHttpSession();
        mvc().perform(post("/login").with(csrf()).session(session)
                .param("username", email)
                .param("password", password));
        return session;
    }

    private Mascota crearMascotaPara(Usuario cliente) {
        Mascota mascota = new Mascota();
        mascota.setNombre("Luna");
        mascota.setEspecie("Gato");
        mascota.setCliente(cliente);
        return mascotaRepository.save(mascota);
    }

    private Usuario doctorSeed() {
        return usuarioRepository.findByEmail("doctor@luaspets.com").orElseThrow();
    }

    // 14:00 a 2+ dias: dentro del horario y lejos del limite de 24 h (ver el
    // comentario equivalente en CitaIntegrationTest).
    private LocalDateTime fechaFutura(long diasAdelante) {
        return LocalDateTime.now().plusDays(diasAdelante).withHour(14).withMinute(0).withSecond(0).withNano(0);
    }

    private Cita agendarComoCliente(MockHttpSession sesion, Usuario cliente, Mascota mascota, LocalDateTime fecha)
            throws Exception {
        mvc().perform(post("/cliente/citas/nueva").with(csrf()).session(sesion)
                .param("mascotaId", mascota.getId().toString())
                .param("doctorId", doctorSeed().getId().toString())
                .param("fechaHora", fecha.format(FORMAT))
                .param("motivo", "Control general"))
                .andExpect(redirectedUrl("/cliente/citas?exito"));
        return citaRepository.findByMascotaClienteIdOrderByFechaHoraDesc(cliente.getId()).get(0);
    }

    @Test
    void disponibilidadMarcaComoOcupadoElHorarioDeUnaCitaActiva() throws Exception {
        MockHttpSession sesion = registrarYLoguearCliente("slots.ocupado@test.com");
        Usuario cliente = usuarioRepository.findByEmail("slots.ocupado@test.com").orElseThrow();
        Mascota mascota = crearMascotaPara(cliente);
        LocalDateTime fecha = fechaFutura(2);
        agendarComoCliente(sesion, cliente, mascota, fecha);

        mvc().perform(get("/cliente/api/citas/disponibilidad").session(sesion)
                .param("doctorId", doctorSeed().getId().toString())
                .param("fecha", fecha.toLocalDate().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(24)))
                .andExpect(jsonPath("$[0].hora").value("08:00"))
                .andExpect(jsonPath("$[23].hora").value("19:30"))
                .andExpect(jsonPath("$[?(@.hora == '14:00')].disponible", hasItem(false)))
                .andExpect(jsonPath("$[?(@.hora == '14:00')].motivo", hasItem("Ocupado")));
    }

    @Test
    void disponibilidadAlReprogramarNoCuentaLaPropiaCitaComoOcupada() throws Exception {
        MockHttpSession sesion = registrarYLoguearCliente("slots.excluir@test.com");
        Usuario cliente = usuarioRepository.findByEmail("slots.excluir@test.com").orElseThrow();
        Mascota mascota = crearMascotaPara(cliente);
        LocalDateTime fecha = fechaFutura(2);
        Cita cita = agendarComoCliente(sesion, cliente, mascota, fecha);

        mvc().perform(get("/cliente/api/citas/disponibilidad").session(sesion)
                .param("doctorId", doctorSeed().getId().toString())
                .param("fecha", fecha.toLocalDate().toString())
                .param("excluirCitaId", cita.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.hora == '14:00')].disponible", hasItem(true)));
    }

    @Test
    void disponibilidadMarcaComoPasadosLosHorariosDeHoyYRechazaUnNoDoctor() throws Exception {
        MockHttpSession sesion = registrarYLoguearCliente("slots.pasado@test.com");
        Usuario cliente = usuarioRepository.findByEmail("slots.pasado@test.com").orElseThrow();

        mvc().perform(get("/cliente/api/citas/disponibilidad").session(sesion)
                .param("doctorId", doctorSeed().getId().toString())
                .param("fecha", LocalDateTime.now().toLocalDate().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].disponible", org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is(false))))
                .andExpect(jsonPath("$[0].motivo").value("Pasado"));

        mvc().perform(get("/cliente/api/citas/disponibilidad").session(sesion)
                .param("doctorId", cliente.getId().toString())
                .param("fecha", fechaFutura(2).toLocalDate().toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void preseleccionDeMascotaAjenaSeIgnoraYLaPropiaSeAplica() throws Exception {
        registrarYLoguearCliente("preselect.duena@test.com");
        Usuario duena = usuarioRepository.findByEmail("preselect.duena@test.com").orElseThrow();
        Mascota ajena = crearMascotaPara(duena);

        MockHttpSession sesionOtro = registrarYLoguearCliente("preselect.otro@test.com");
        Usuario otro = usuarioRepository.findByEmail("preselect.otro@test.com").orElseThrow();
        Mascota propia = crearMascotaPara(otro);

        mvc().perform(get("/cliente/citas/nueva").session(sesionOtro).param("mascotaId", ajena.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(model().attributeDoesNotExist("formMascotaId"));

        mvc().perform(get("/cliente/citas/nueva").session(sesionOtro).param("mascotaId", propia.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(model().attribute("formMascotaId", propia.getId()));
    }

    @Test
    void doctorCancelaConMotivoYElClienteRecibeLaNotificacion() throws Exception {
        MockHttpSession sesion = registrarYLoguearCliente("cancela.doctor@test.com");
        Usuario cliente = usuarioRepository.findByEmail("cancela.doctor@test.com").orElseThrow();
        Mascota mascota = crearMascotaPara(cliente);
        Cita cita = agendarComoCliente(sesion, cliente, mascota, fechaFutura(2));

        MockHttpSession sesionDoctor = loguearComo("doctor@luaspets.com", "doctor123");
        mvc().perform(post("/doctor/citas/{id}/cancelar", cita.getId()).with(csrf()).session(sesionDoctor)
                .param("motivo", "Emergencia quirúrgica")
                .param("volver", "vista=lista"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/doctor/citas?vista=lista"))
                .andExpect(flash().attributeExists("exito"));

        assertThat(citaRepository.findById(cita.getId()).orElseThrow().getEstado()).isEqualTo(EstadoCita.CANCELADA);
        List<Notificacion> notificaciones = notificacionRepository
                .findByDestinatarioIdOrderByFechaCreacionDesc(cliente.getId());
        assertThat(notificaciones).anySatisfy(n -> {
            assertThat(n.getTipo()).isEqualTo(TipoNotificacion.CITA_CANCELADA);
            assertThat(n.getMensaje()).contains("Emergencia quirúrgica");
        });
    }

    @Test
    void cancelarConMotivoDemasiadoCortoEsRechazado() throws Exception {
        MockHttpSession sesion = registrarYLoguearCliente("cancela.corto@test.com");
        Usuario cliente = usuarioRepository.findByEmail("cancela.corto@test.com").orElseThrow();
        Mascota mascota = crearMascotaPara(cliente);
        Cita cita = agendarComoCliente(sesion, cliente, mascota, fechaFutura(2));

        MockHttpSession sesionDoctor = loguearComo("doctor@luaspets.com", "doctor123");
        mvc().perform(post("/doctor/citas/{id}/cancelar", cita.getId()).with(csrf()).session(sesionDoctor)
                .param("motivo", "  no "))
                .andExpect(flash().attributeExists("error"));

        assertThat(citaRepository.findById(cita.getId()).orElseThrow().getEstado()).isEqualTo(EstadoCita.PENDIENTE);
    }

    @Test
    void noSePuedeCancelarUnaCitaAtendida() throws Exception {
        MockHttpSession sesion = registrarYLoguearCliente("cancela.atendida@test.com");
        Usuario cliente = usuarioRepository.findByEmail("cancela.atendida@test.com").orElseThrow();
        Mascota mascota = crearMascotaPara(cliente);
        Cita cita = agendarComoCliente(sesion, cliente, mascota, fechaFutura(2));

        MockHttpSession sesionDoctor = loguearComo("doctor@luaspets.com", "doctor123");
        mvc().perform(post("/doctor/citas/{id}/atender", cita.getId()).with(csrf()).session(sesionDoctor)
                .param("diagnostico", "Sano")
                .param("tratamiento", "Ninguno"));
        assertThat(citaRepository.findById(cita.getId()).orElseThrow().getEstado()).isEqualTo(EstadoCita.ATENDIDA);

        mvc().perform(post("/doctor/citas/{id}/cancelar", cita.getId()).with(csrf()).session(sesionDoctor)
                .param("motivo", "Motivo suficientemente largo"))
                .andExpect(flash().attribute("error", "Solo se pueden cancelar citas pendientes o confirmadas"));

        MockHttpSession sesionAdmin = loguearComo("admin@luaspets.com", "admin123");
        mvc().perform(post("/admin/citas/{id}/cancelar", cita.getId()).with(csrf()).session(sesionAdmin)
                .param("motivo", "Motivo suficientemente largo")
                .param("vista", "lista"))
                .andExpect(redirectedUrl("/admin/citas?vista=lista"))
                .andExpect(flash().attribute("error", "Solo se pueden cancelar citas pendientes o confirmadas"));

        assertThat(citaRepository.findById(cita.getId()).orElseThrow().getEstado()).isEqualTo(EstadoCita.ATENDIDA);
    }

    @Test
    void adminCancelaConMotivo() throws Exception {
        MockHttpSession sesion = registrarYLoguearCliente("cancela.admin@test.com");
        Usuario cliente = usuarioRepository.findByEmail("cancela.admin@test.com").orElseThrow();
        Mascota mascota = crearMascotaPara(cliente);
        Cita cita = agendarComoCliente(sesion, cliente, mascota, fechaFutura(2));

        MockHttpSession sesionAdmin = loguearComo("admin@luaspets.com", "admin123");
        mvc().perform(post("/admin/citas/{id}/cancelar", cita.getId()).with(csrf()).session(sesionAdmin)
                .param("motivo", "La clínica cerrará ese día")
                .param("vista", "lista"))
                .andExpect(redirectedUrl("/admin/citas?vista=lista"))
                .andExpect(flash().attributeExists("exito"));

        assertThat(citaRepository.findById(cita.getId()).orElseThrow().getEstado()).isEqualTo(EstadoCita.CANCELADA);
    }

    @Test
    void doctorNoPuedeCancelarCitaDeOtroDoctor() throws Exception {
        MockHttpSession sesion = registrarYLoguearCliente("cancela.ajena@test.com");
        Usuario cliente = usuarioRepository.findByEmail("cancela.ajena@test.com").orElseThrow();
        Mascota mascota = crearMascotaPara(cliente);
        Cita cita = agendarComoCliente(sesion, cliente, mascota, fechaFutura(2));

        MockHttpSession sesionOtroDoctor = loguearComo("lucio@gmail.com", "doctor123");
        mvc().perform(post("/doctor/citas/{id}/cancelar", cita.getId()).with(csrf()).session(sesionOtroDoctor)
                .param("motivo", "No me corresponde"))
                .andExpect(status().isForbidden());

        assertThat(citaRepository.findById(cita.getId()).orElseThrow().getEstado()).isEqualTo(EstadoCita.PENDIENTE);
    }

    @Test
    void noAsistioSoloAplicaACitasVencidas() throws Exception {
        registrarYLoguearCliente("no.asistio@test.com");
        Usuario cliente = usuarioRepository.findByEmail("no.asistio@test.com").orElseThrow();
        Mascota mascota = crearMascotaPara(cliente);

        Cita vencida = new Cita();
        vencida.setMascota(mascota);
        vencida.setDoctor(doctorSeed());
        vencida.setFechaHora(LocalDateTime.now().minusDays(1).withHour(9).withMinute(0).withSecond(0).withNano(0));
        vencida.setMotivo("Vacunación");
        vencida.setEstado(EstadoCita.CONFIRMADA);
        vencida.setFechaCreacion(LocalDateTime.now().minusDays(3));
        vencida = citaRepository.save(vencida);

        Cita futura = new Cita();
        futura.setMascota(mascota);
        futura.setDoctor(doctorSeed());
        futura.setFechaHora(fechaFutura(4));
        futura.setMotivo("Control general");
        futura.setEstado(EstadoCita.PENDIENTE);
        futura.setFechaCreacion(LocalDateTime.now());
        futura = citaRepository.save(futura);

        MockHttpSession sesionDoctor = loguearComo("doctor@luaspets.com", "doctor123");
        mvc().perform(post("/doctor/citas/{id}/no-asistio", vencida.getId()).with(csrf()).session(sesionDoctor)
                .param("volver", "dashboard"))
                .andExpect(redirectedUrl("/doctor/dashboard"))
                .andExpect(flash().attributeExists("exito"));
        assertThat(citaRepository.findById(vencida.getId()).orElseThrow().getEstado()).isEqualTo(EstadoCita.CANCELADA);
        assertThat(notificacionRepository.findByDestinatarioIdOrderByFechaCreacionDesc(cliente.getId()))
                .anySatisfy(n -> assertThat(n.getMensaje()).contains(CitaService.MOTIVO_NO_ASISTIO));

        mvc().perform(post("/doctor/citas/{id}/no-asistio", futura.getId()).with(csrf()).session(sesionDoctor))
                .andExpect(flash().attributeExists("error"));
        assertThat(citaRepository.findById(futura.getId()).orElseThrow().getEstado()).isEqualTo(EstadoCita.PENDIENTE);
    }

    @Test
    void vistasConAccionesDeCancelacionSeRenderizan() throws Exception {
        MockHttpSession sesion = registrarYLoguearCliente("vistas.cancelar@test.com");
        Usuario cliente = usuarioRepository.findByEmail("vistas.cancelar@test.com").orElseThrow();
        Mascota mascota = crearMascotaPara(cliente);
        Cita cita = agendarComoCliente(sesion, cliente, mascota, fechaFutura(2));

        mvc().perform(get("/cliente/citas/nueva").session(sesion)).andExpect(status().isOk());
        mvc().perform(get("/cliente/citas/{id}/reprogramar", cita.getId()).session(sesion))
                .andExpect(status().isOk());

        MockHttpSession sesionDoctor = loguearComo("doctor@luaspets.com", "doctor123");
        mvc().perform(get("/doctor/citas").param("vista", "lista").session(sesionDoctor)).andExpect(status().isOk());
        mvc().perform(get("/doctor/citas/{id}/atender", cita.getId()).session(sesionDoctor))
                .andExpect(status().isOk());
        mvc().perform(get("/doctor/dashboard").session(sesionDoctor)).andExpect(status().isOk());

        MockHttpSession sesionAdmin = loguearComo("admin@luaspets.com", "admin123");
        mvc().perform(get("/admin/citas").param("vista", "lista").session(sesionAdmin)).andExpect(status().isOk());
        mvc().perform(get("/admin/citas").session(sesionAdmin)).andExpect(status().isOk());
    }
}
