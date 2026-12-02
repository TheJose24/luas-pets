package com.luaspets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.luaspets.config.DemoDataSeeder;
import com.luaspets.config.DemoResetRunner;
import com.luaspets.model.Rol;
import com.luaspets.model.Usuario;
import com.luaspets.model.EstadoPedido;
import com.luaspets.repository.CitaRepository;
import com.luaspets.repository.MascotaRepository;
import com.luaspets.repository.PedidoRepository;
import com.luaspets.repository.UsuarioRepository;

/**
 * Modo demostración de la feria: reset + siembra enriquecida + accesos rápidos
 * en el login. Usa su propia base H2 para no interferir con otros contextos.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:luaspets_demo;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "luaspets.demo.enabled=true",
        "luaspets.demo.seed=true",
        "luaspets.demo.reset=true" })
@ActiveProfiles("test")
class DemoModeIntegrationTest {

    @Autowired WebApplicationContext context;
    @Autowired DemoDataSeeder demoDataSeeder;
    @Autowired DemoResetRunner demoResetRunner;
    @Autowired UsuarioRepository usuarioRepository;
    @Autowired MascotaRepository mascotaRepository;
    @Autowired CitaRepository citaRepository;
    @Autowired PedidoRepository pedidoRepository;

    @Test
    void siembraAgendaDeHoyClientesYPedidosDeFormaIdempotente() throws Exception {
        assertThat(usuarioRepository.existsByEmail("maria.quispe@demo.luaspets.com")).isTrue();
        long doctorId = usuarioRepository.findByEmail("doctor@luaspets.com").orElseThrow().getId();
        LocalDate hoy = LocalDate.now();
        long citasHoyDoctor = citaRepository.findAll().stream()
                .filter(c -> c.getDoctor().getId().equals(doctorId))
                .filter(c -> c.getFechaHora().toLocalDate().equals(hoy))
                .count();
        assertThat(citasHoyDoctor).isGreaterThanOrEqualTo(5);
        assertThat(pedidoRepository.findAll()).extracting(p -> p.getEstado())
                .contains(EstadoPedido.PENDIENTE, EstadoPedido.CONFIRMADO, EstadoPedido.ENTREGADO);

        long mascotas = mascotaRepository.count();
        long citas = citaRepository.count();
        demoDataSeeder.run();
        assertThat(mascotaRepository.count()).isEqualTo(mascotas);
        assertThat(citaRepository.count()).isEqualTo(citas);
    }

    @Test
    void loginMuestraAccesosRapidosEnModoDemo() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity())
                .build();
        String html = mvc.perform(get("/login")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(html).contains("lp-demo-account", "data-demo-email=\"cliente@luaspets.com\"",
                "<title>Iniciar sesión - Luas Pets</title>");
    }

    @Test
    void elResetNoBorraVisitantesSiYaSeReinicioHoy() {
        Usuario visitante = new Usuario();
        visitante.setNombre("Visitante");
        visitante.setApellido("Feria");
        visitante.setEmail("visitante.feria@test.local");
        visitante.setPassword("x");
        visitante.setRol(Rol.CLIENTE);
        visitante.setActivo(true);
        visitante.setFechaRegistro(java.time.LocalDateTime.now());
        usuarioRepository.save(visitante);

        demoResetRunner.run();

        assertThat(usuarioRepository.existsByEmail("visitante.feria@test.local")).isTrue();
    }
}
