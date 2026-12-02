package com.luaspets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.luaspets.model.EstadoMascota;
import com.luaspets.model.Mascota;
import com.luaspets.model.Producto;
import com.luaspets.repository.MascotaRepository;
import com.luaspets.repository.ProductoRepository;
import com.luaspets.service.ImagenStorageService;
import com.luaspets.service.ProductoService;

/** Subida real de fotos, edición y baja de mascotas. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class FotoMascotaIntegrationTest {

    /** PNG mínimo válido (1x1). */
    private static final byte[] PNG = {
        (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 'I', 'H', 'D', 'R',
        0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0, 0x1F, 0x15, (byte) 0xC4, (byte) 0x89 };

    @Autowired WebApplicationContext context;
    @Autowired MascotaRepository mascotaRepository;
    @Autowired ProductoRepository productoRepository;
    @Autowired ProductoService productoService;
    @Autowired ImagenStorageService imagenStorageService;

    private MockMvc mockMvc;

    private MockMvc mvc() {
        if (mockMvc == null) {
            mockMvc = MockMvcBuilders.webAppContextSetup(context)
                    .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity())
                    .build();
        }
        return mockMvc;
    }

    private MockHttpSession cliente(String email) throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc().perform(post("/registro").with(csrf()).session(session)
                .param("nombre", "Foto").param("apellido", "Tester").param("email", email)
                .param("password", "clave123").param("confirmPassword", "clave123").param("telefono", "987654321"));
        mvc().perform(post("/login").with(csrf()).session(session)
                .param("username", email).param("password", "clave123"));
        return session;
    }

    private Path enDisco(String rutaPublica) {
        return imagenStorageService.getRaiz().resolve(rutaPublica.substring(ImagenStorageService.PREFIJO_PUBLICO.length()));
    }

    @Test
    void registrarConFotoLaGuardaEnDiscoYLlevaAlPerfil() throws Exception {
        MockHttpSession s = cliente("foto1@test.local");
        String destino = mvc().perform(multipart("/cliente/mascotas/nueva")
                .file(new MockMultipartFile("foto", "mi-perro.png", "image/png", PNG))
                .with(csrf()).session(s)
                .param("nombre", "Toby").param("especie", "Perro")
                .param("fotoUrl", "https://malicioso.example/x.png"))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();

        Mascota m = mascotaRepository.findAll().stream().filter(x -> "Toby".equals(x.getNombre())).findFirst().orElseThrow();
        assertThat(destino).isEqualTo("/cliente/mascotas/" + m.getId() + "?nueva");
        assertThat(m.getFotoUrl()).startsWith("/uploads/mascotas/").endsWith(".png");
        assertThat(Files.exists(enDisco(m.getFotoUrl()))).isTrue();
        mvc().perform(get(m.getFotoUrl()).session(s)).andExpect(status().isOk());
    }

    @Test
    void unArchivoQueNoEsImagenSeRechazaSinCrearLaMascota() throws Exception {
        MockHttpSession s = cliente("foto2@test.local");
        long antes = mascotaRepository.count();
        mvc().perform(multipart("/cliente/mascotas/nueva")
                .file(new MockMultipartFile("foto", "foto.png", "image/png", "no soy una imagen".getBytes()))
                .with(csrf()).session(s)
                .param("nombre", "Falso").param("especie", "Gato"))
                .andExpect(status().isOk())
                .andExpect(view().name("cliente/mascotas/formulario"))
                .andExpect(model().attributeExists("error"));
        assertThat(mascotaRepository.count()).isEqualTo(antes);
    }

    @Test
    void editarCambiaDatosYFotoYBorraLaAnterior() throws Exception {
        MockHttpSession s = cliente("foto3@test.local");
        mvc().perform(multipart("/cliente/mascotas/nueva")
                .file(new MockMultipartFile("foto", "a.png", "image/png", PNG))
                .with(csrf()).session(s).param("nombre", "Nala").param("especie", "Gato"));
        Mascota m = mascotaRepository.findAll().stream().filter(x -> "Nala".equals(x.getNombre())).findFirst().orElseThrow();
        String urlAnterior = m.getFotoUrl();
        Path anterior = enDisco(urlAnterior);

        mvc().perform(multipart("/cliente/mascotas/" + m.getId() + "/editar")
                .file(new MockMultipartFile("foto", "b.png", "image/png", PNG))
                .with(csrf()).session(s)
                .param("nombre", "Nala Luna").param("especie", "Gato").param("peso", "4.5"))
                .andExpect(redirectedUrl("/cliente/mascotas/" + m.getId() + "?actualizada"));

        Mascota editada = mascotaRepository.findById(m.getId()).orElseThrow();
        assertThat(editada.getNombre()).isEqualTo("Nala Luna");
        assertThat(editada.getPeso()).isEqualByComparingTo(new BigDecimal("4.5"));
        assertThat(editada.getFotoUrl()).isNotEqualTo(urlAnterior);
        assertThat(Files.exists(anterior)).isFalse();

        mvc().perform(multipart("/cliente/mascotas/" + m.getId() + "/editar")
                .with(csrf()).session(s)
                .param("nombre", "Nala Luna").param("especie", "Gato").param("quitarFoto", "true"));
        assertThat(mascotaRepository.findById(m.getId()).orElseThrow().getFotoUrl()).isNull();
    }

    @Test
    void darDeBajaOcultaLaMascotaYOtroClienteNoPuede() throws Exception {
        MockHttpSession duenio = cliente("foto4@test.local");
        mvc().perform(multipart("/cliente/mascotas/nueva").with(csrf()).session(duenio)
                .param("nombre", "Coco").param("especie", "Ave"));
        Mascota m = mascotaRepository.findAll().stream().filter(x -> "Coco".equals(x.getNombre())).findFirst().orElseThrow();

        MockHttpSession intruso = cliente("foto5@test.local");
        mvc().perform(post("/cliente/mascotas/" + m.getId() + "/baja").with(csrf()).session(intruso))
                .andExpect(status().isNotFound());
        mvc().perform(get("/cliente/mascotas/" + m.getId() + "/editar").session(intruso))
                .andExpect(status().isForbidden());

        mvc().perform(post("/cliente/mascotas/" + m.getId() + "/baja").with(csrf()).session(duenio))
                .andExpect(redirectedUrl("/cliente/mascotas?baja"));
        assertThat(mascotaRepository.findById(m.getId()).orElseThrow().getEstado()).isEqualTo(EstadoMascota.INACTIVO);
        String html = mvc().perform(get("/cliente/mascotas").session(duenio)).andReturn().getResponse().getContentAsString();
        assertThat(html).doesNotContain(">Coco<");
    }

    @Test
    void editarProductoSinNuevaImagenConservaLaActual() {
        Producto p = new Producto();
        p.setNombre("Arnés");
        p.setPrecio(new BigDecimal("30.00"));
        p.setStock(5);
        p.setCategoria("Accesorios");
        p.setImagenUrl("/images/collar-ajustable.jpg");
        p.setActivo(true);
        p = productoRepository.save(p);

        Producto datos = new Producto();
        datos.setNombre("Arnés acolchado");
        datos.setPrecio(new BigDecimal("35.00"));
        datos.setStock(5);
        datos.setCategoria("Accesorios");
        assertThat(productoService.actualizarProducto(p.getId(), datos)).isNull();
        assertThat(productoRepository.findById(p.getId()).orElseThrow().getImagenUrl()).isEqualTo("/images/collar-ajustable.jpg");
    }
}
