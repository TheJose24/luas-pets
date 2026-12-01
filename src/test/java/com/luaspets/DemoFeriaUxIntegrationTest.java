package com.luaspets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.luaspets.model.EstadoPedido;
import com.luaspets.model.Pedido;
import com.luaspets.model.Producto;
import com.luaspets.model.Rol;
import com.luaspets.model.Usuario;
import com.luaspets.repository.PedidoRepository;
import com.luaspets.repository.ProductoRepository;
import com.luaspets.repository.UsuarioRepository;
import com.luaspets.service.UsuarioService;

/**
 * Mejoras de UX para la feria: confirmacion de pedido, cancelacion por el
 * cliente y por el admin (con devolucion de stock), recuperacion de acceso
 * asistida por el admin, edicion de doctores y etiquetas legibles de estado.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DemoFeriaUxIntegrationTest {

    private static final String ADMIN_EMAIL = "admin@luaspets.com";
    private static final String ADMIN_PASSWORD = "admin123";

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private ProductoRepository productoRepository;

    @Autowired
    private PedidoRepository pedidoRepository;

    @Autowired
    private UsuarioService usuarioService;

    @Autowired
    private PasswordEncoder passwordEncoder;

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
                .param("apellido", "Feria")
                .param("email", email)
                .param("password", "clave123")
                .param("confirmPassword", "clave123")
                .param("telefono", "987654321"));
        mvc().perform(post("/login").with(csrf()).session(session)
                .param("username", email)
                .param("password", "clave123"))
                .andExpect(redirectedUrl("/cliente/dashboard"));
        return session;
    }

    private Producto crearProducto(String nombre, int stock) {
        Producto producto = new Producto();
        producto.setNombre(nombre);
        producto.setDescripcion("Producto de prueba");
        producto.setPrecio(new BigDecimal("15.00"));
        producto.setStock(stock);
        producto.setCategoria("Accesorios");
        producto.setImagenUrl("/images/collar-ajustable.jpg");
        producto.setActivo(true);
        return productoRepository.save(producto);
    }

    /** Agrega al carrito y confirma; devuelve el id del pedido creado. */
    private Long comprar(MockHttpSession session, Producto producto, int cantidad) throws Exception {
        mvc().perform(post("/cliente/api/carrito/agregar").with(csrf()).session(session)
                .param("productoId", producto.getId().toString())
                .param("cantidad", String.valueOf(cantidad)))
                .andExpect(status().isOk());
        MvcResult resultado = mvc().perform(post("/cliente/carrito/confirmar").with(csrf()).session(session))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String destino = resultado.getResponse().getRedirectedUrl();
        assertThat(destino).matches("/cliente/pedidos/\\d+\\?nuevo");
        return Long.valueOf(destino.substring("/cliente/pedidos/".length(), destino.indexOf('?')));
    }

    private int stockDe(Producto producto) {
        return productoRepository.findById(producto.getId()).orElseThrow().getStock();
    }

    @Test
    void confirmarPedidoRedirigeAlDetalleConEncabezadoDeConfirmacion() throws Exception {
        MockHttpSession session = registrarYLoguearCliente("feria.confirma@test.com");
        Producto producto = crearProducto("Peine de cerdas", 5);

        Long pedidoId = comprar(session, producto, 2);

        mvc().perform(get("/cliente/pedidos/" + pedidoId).param("nuevo", "").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("¡Pedido recibido!")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Seguir comprando")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("lp-order-steps")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(">Pendiente</span>")))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString(">PENDIENTE<"))));

        // Sin ?nuevo es el detalle normal, sin el encabezado de exito.
        mvc().perform(get("/cliente/pedidos/" + pedidoId).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("¡Pedido recibido!"))));
    }

    @Test
    void clienteCancelaPedidoPendienteYSeDevuelveElStock() throws Exception {
        MockHttpSession session = registrarYLoguearCliente("feria.cancela@test.com");
        Producto producto = crearProducto("Cepillo dental canino", 10);
        Long pedidoId = comprar(session, producto, 3);
        assertThat(stockDe(producto)).isEqualTo(7);

        mvc().perform(post("/cliente/pedidos/" + pedidoId + "/cancelar").with(csrf()).session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cliente/pedidos/" + pedidoId))
                .andExpect(flash().attributeExists("exito"));

        assertThat(pedidoRepository.findById(pedidoId).orElseThrow().getEstado()).isEqualTo(EstadoPedido.CANCELADO);
        assertThat(stockDe(producto)).isEqualTo(10);

        // Un segundo intento (doble clic) no devuelve el stock otra vez.
        mvc().perform(post("/cliente/pedidos/" + pedidoId + "/cancelar").with(csrf()).session(session))
                .andExpect(redirectedUrl("/cliente/pedidos/" + pedidoId))
                .andExpect(flash().attributeExists("error"));
        assertThat(stockDe(producto)).isEqualTo(10);

        mvc().perform(get("/cliente/pedidos/" + pedidoId).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(">Cancelado</span>")));
    }

    @Test
    void clienteNoPuedeCancelarUnPedidoYaConfirmado() throws Exception {
        MockHttpSession session = registrarYLoguearCliente("feria.confirmado@test.com");
        Producto producto = crearProducto("Snack dental", 10);
        Long pedidoId = comprar(session, producto, 2);
        Pedido pedido = pedidoRepository.findById(pedidoId).orElseThrow();
        pedido.setEstado(EstadoPedido.CONFIRMADO);
        pedidoRepository.saveAndFlush(pedido);

        mvc().perform(post("/cliente/pedidos/" + pedidoId + "/cancelar").with(csrf()).session(session))
                .andExpect(redirectedUrl("/cliente/pedidos/" + pedidoId))
                .andExpect(flash().attribute("error", "Solo puedes cancelar un pedido mientras está pendiente"));

        assertThat(pedidoRepository.findById(pedidoId).orElseThrow().getEstado()).isEqualTo(EstadoPedido.CONFIRMADO);
        assertThat(stockDe(producto)).isEqualTo(8);
    }

    @Test
    void clienteNoPuedeCancelarElPedidoDeOtroCliente() throws Exception {
        MockHttpSession duenio = registrarYLoguearCliente("feria.duenio@test.com");
        Producto producto = crearProducto("Juguete de cuerda", 10);
        Long pedidoId = comprar(duenio, producto, 1);

        MockHttpSession intruso = registrarYLoguearCliente("feria.intruso@test.com");
        mvc().perform(post("/cliente/pedidos/" + pedidoId + "/cancelar").with(csrf()).session(intruso))
                .andExpect(status().isForbidden());

        assertThat(pedidoRepository.findById(pedidoId).orElseThrow().getEstado()).isEqualTo(EstadoPedido.PENDIENTE);
        assertThat(stockDe(producto)).isEqualTo(9);
    }

    @Test
    void adminCancelaPedidoPendienteYSeDevuelveElStock() throws Exception {
        MockHttpSession cliente = registrarYLoguearCliente("feria.admincancela@test.com");
        Producto producto = crearProducto("Arnés acolchado", 6);
        Long pedidoId = comprar(cliente, producto, 4);
        Long confirmadoId = comprar(cliente, producto, 1);
        assertThat(stockDe(producto)).isEqualTo(1);

        MockHttpSession admin = MfaTestSupport.adminLogin(mvc(), webApplicationContext, ADMIN_EMAIL, ADMIN_PASSWORD);
        mvc().perform(post("/admin/pedidos/" + pedidoId + "/estado").with(csrf()).session(admin)
                .param("nuevoEstado", "CANCELADO"))
                .andExpect(redirectedUrl("/admin/pedidos"))
                .andExpect(flash().attributeExists("exito"));
        assertThat(pedidoRepository.findById(pedidoId).orElseThrow().getEstado()).isEqualTo(EstadoPedido.CANCELADO);
        assertThat(stockDe(producto)).isEqualTo(5);

        // CANCELADO solo es valido desde PENDIENTE.
        mvc().perform(post("/admin/pedidos/" + confirmadoId + "/estado").with(csrf()).session(admin)
                .param("nuevoEstado", "CONFIRMADO"));
        mvc().perform(post("/admin/pedidos/" + confirmadoId + "/estado").with(csrf()).session(admin)
                .param("nuevoEstado", "CANCELADO"))
                .andExpect(flash().attribute("error", "No se puede cambiar un pedido confirmado a cancelado"));
        assertThat(stockDe(producto)).isEqualTo(5);

        // Un pedido cancelado ya no avanza.
        mvc().perform(post("/admin/pedidos/" + pedidoId + "/estado").with(csrf()).session(admin)
                .param("nuevoEstado", "ENTREGADO"))
                .andExpect(flash().attribute("error", "No se puede cambiar un pedido cancelado a entregado"));

        mvc().perform(get("/admin/pedidos/" + pedidoId).session(admin))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Pedido cancelado: el stock ya fue devuelto")));
        mvc().perform(get("/admin/pedidos/" + confirmadoId).session(admin))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("modalCancelarPedidoAdmin"))));

        mvc().perform(get("/admin/pedidos").param("estado", "CANCELADO").session(admin))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(">Cancelado</span>")));
    }

    @Test
    void adminRestablecePasswordDeClienteYLaAnteriorDejaDeFuncionar() throws Exception {
        MockHttpSession sesionCliente = registrarYLoguearCliente("feria.olvido@test.com");
        Usuario cliente = usuarioRepository.findByEmail("feria.olvido@test.com").orElseThrow();

        MockHttpSession admin = MfaTestSupport.adminLogin(mvc(), webApplicationContext, ADMIN_EMAIL, ADMIN_PASSWORD);
        mvc().perform(get("/admin/clientes").session(admin))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("feria.olvido@test.com")));

        MvcResult resultado = mvc().perform(post("/admin/clientes/" + cliente.getId() + "/restablecer-password")
                .with(csrf()).session(admin))
                .andExpect(redirectedUrl("/admin/clientes"))
                .andExpect(flash().attributeExists("passwordTemporal"))
                .andReturn();
        String temporal = (String) resultado.getFlashMap().get("passwordTemporal");
        assertThat(temporal).hasSize(10);

        // La sesion abierta del cliente queda invalidada (securityVersion).
        mvc().perform(get("/cliente/dashboard").session(sesionCliente))
                .andExpect(status().is3xxRedirection());

        mvc().perform(post("/login").with(csrf())
                .param("username", "feria.olvido@test.com")
                .param("password", "clave123"))
                .andExpect(redirectedUrl("/login?error"));
        mvc().perform(post("/login").with(csrf())
                .param("username", "feria.olvido@test.com")
                .param("password", temporal))
                .andExpect(redirectedUrl("/cliente/dashboard"));
    }

    @Test
    void restablecerPasswordRequiereRolAdminYCsrf() throws Exception {
        MockHttpSession cliente = registrarYLoguearCliente("feria.noadmin@test.com");
        Usuario usuario = usuarioRepository.findByEmail("feria.noadmin@test.com").orElseThrow();

        mvc().perform(post("/admin/clientes/" + usuario.getId() + "/restablecer-password").with(csrf())
                .session(cliente))
                .andExpect(status().isForbidden());

        MockHttpSession admin = MfaTestSupport.adminLogin(mvc(), webApplicationContext, ADMIN_EMAIL, ADMIN_PASSWORD);
        mvc().perform(post("/admin/clientes/" + usuario.getId() + "/restablecer-password").session(admin))
                .andExpect(status().isForbidden());

        // El endpoint de clientes no sirve para restablecer a un admin.
        Usuario adminUsuario = usuarioRepository.findByEmail(ADMIN_EMAIL).orElseThrow();
        mvc().perform(post("/admin/clientes/" + adminUsuario.getId() + "/restablecer-password").with(csrf())
                .session(admin))
                .andExpect(flash().attributeExists("error"));
        assertThat(passwordEncoder.matches(ADMIN_PASSWORD,
                usuarioRepository.findByEmail(ADMIN_EMAIL).orElseThrow().getPassword())).isTrue();
    }

    @Test
    void adminEditaDoctorSinCambiarEmailNiPasswordSiSeDejaEnBlanco() throws Exception {
        Usuario nuevo = new Usuario();
        nuevo.setNombre("Ana");
        nuevo.setApellido("Vet");
        nuevo.setEmail("feria.doctora@test.com");
        nuevo.setPassword("doctora123");
        Usuario doctor = usuarioService.crearDoctor(nuevo);

        MockHttpSession admin = MfaTestSupport.adminLogin(mvc(), webApplicationContext, ADMIN_EMAIL, ADMIN_PASSWORD);
        mvc().perform(get("/admin/doctores/" + doctor.getId() + "/editar").session(admin))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Guardar cambios")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("feria.doctora@test.com")));

        mvc().perform(post("/admin/doctores/" + doctor.getId() + "/editar").with(csrf()).session(admin)
                .param("nombre", "Ana María")
                .param("apellido", "Quispe")
                .param("email", "otro@test.com")
                .param("telefono", "912345678")
                .param("password", ""))
                .andExpect(redirectedUrl("/admin/doctores"))
                .andExpect(flash().attributeExists("exito"));

        Usuario editado = usuarioRepository.findById(doctor.getId()).orElseThrow();
        assertThat(editado.getNombre()).isEqualTo("Ana María");
        assertThat(editado.getApellido()).isEqualTo("Quispe");
        assertThat(editado.getTelefono()).isEqualTo("912345678");
        assertThat(editado.getEmail()).isEqualTo("feria.doctora@test.com");
        assertThat(editado.getRol()).isEqualTo(Rol.DOCTOR);
        assertThat(passwordEncoder.matches("doctora123", editado.getPassword())).isTrue();

        mvc().perform(post("/admin/doctores/" + doctor.getId() + "/editar").with(csrf()).session(admin)
                .param("nombre", "Ana María")
                .param("apellido", "Quispe")
                .param("telefono", "12345"))
                .andExpect(redirectedUrl("/admin/doctores/" + doctor.getId() + "/editar"))
                .andExpect(flash().attribute("error", "El teléfono debe tener 9 dígitos"));
    }

    @Test
    void adminRestablecePasswordDeDoctor() throws Exception {
        Usuario nuevo = new Usuario();
        nuevo.setNombre("Luis");
        nuevo.setApellido("Vet");
        nuevo.setEmail("feria.doctor.reset@test.com");
        nuevo.setPassword("doctor1234");
        Usuario doctor = usuarioService.crearDoctor(nuevo);

        MockHttpSession admin = MfaTestSupport.adminLogin(mvc(), webApplicationContext, ADMIN_EMAIL, ADMIN_PASSWORD);
        MvcResult resultado = mvc().perform(post("/admin/doctores/" + doctor.getId() + "/restablecer-password")
                .with(csrf()).session(admin))
                .andExpect(redirectedUrl("/admin/doctores"))
                .andReturn();
        String temporal = (String) resultado.getFlashMap().get("passwordTemporal");
        assertThat(temporal).hasSize(10);
        Usuario actualizado = usuarioRepository.findById(doctor.getId()).orElseThrow();
        assertThat(passwordEncoder.matches(temporal, actualizado.getPassword())).isTrue();
        assertThat(passwordEncoder.matches("doctor1234", actualizado.getPassword())).isFalse();
        assertThat(actualizado.getSecurityVersion()).isEqualTo(1);

        // La contraseña temporal se muestra una sola vez (flash) al volver a la lista.
        mvc().perform(get("/admin/doctores").session(admin))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(temporal)))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Restablecer contraseña")));
        mvc().perform(get("/admin/doctores").session(admin))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(temporal))));
    }

    @Test
    void paginaDeRecuperacionEsPublicaYElLoginLaEnlaza() throws Exception {
        mvc().perform(get("/recuperar"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "Acércate al personal de Luas Pets (o al stand) y te restablecemos el acceso")));
        mvc().perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/recuperar")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("¿Olvidaste tu contraseña?")));
    }

    @Test
    void registroUsaTelefonoNumericoYMarcaCamposObligatorios() throws Exception {
        mvc().perform(get("/registro"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("type=\"tel\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("inputmode=\"numeric\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<span class=\"text-danger\">*</span>")));
    }
}
