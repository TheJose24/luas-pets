package com.luaspets.config;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.luaspets.model.Cita;
import com.luaspets.model.DetallePedido;
import com.luaspets.model.EstadoCita;
import com.luaspets.model.EstadoMascota;
import com.luaspets.model.EstadoPedido;
import com.luaspets.model.HistorialMedico;
import com.luaspets.model.Mascota;
import com.luaspets.model.Notificacion;
import com.luaspets.model.Pedido;
import com.luaspets.model.Producto;
import com.luaspets.model.Rol;
import com.luaspets.model.Sexo;
import com.luaspets.model.TipoNotificacion;
import com.luaspets.model.Usuario;
import com.luaspets.repository.CitaRepository;
import com.luaspets.repository.HistorialMedicoRepository;
import com.luaspets.repository.MascotaRepository;
import com.luaspets.repository.NotificacionRepository;
import com.luaspets.repository.PedidoRepository;
import com.luaspets.repository.ProductoRepository;
import com.luaspets.repository.UsuarioRepository;

/**
 * Datos de demostración para la feria: más clientes, mascotas, una agenda de
 * HOY llena para el doctor demo, historiales clínicos, pedidos en distintos
 * estados y notificaciones para los tres roles. Todas las fechas son relativas
 * al día en que arranca la app, así que la demo siempre se ve "viva".
 *
 * Se activa con {@code luaspets.demo.seed=true} (DEMO_SEED). Corre después de
 * {@link DataSeeder} y es idempotente: si ya existe el cliente marcador no
 * vuelve a sembrar.
 */
@Component
@Order(20)
@ConditionalOnProperty(name = "luaspets.demo.seed", havingValue = "true")
public class DemoDataSeeder implements CommandLineRunner {

    static final String MARCADOR_EMAIL = "maria.quispe@demo.luaspets.com";
    static final String PASSWORD_DEMO = "demo1234";
    /** Marca que usa {@link DemoResetRunner} para reiniciar como máximo una vez al día. */
    public static final String TITULO_MARCA = "Datos de demostración cargados";

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final UsuarioRepository usuarioRepository;
    private final MascotaRepository mascotaRepository;
    private final CitaRepository citaRepository;
    private final HistorialMedicoRepository historialMedicoRepository;
    private final PedidoRepository pedidoRepository;
    private final ProductoRepository productoRepository;
    private final NotificacionRepository notificacionRepository;
    private final PasswordEncoder passwordEncoder;

    public DemoDataSeeder(UsuarioRepository usuarioRepository, MascotaRepository mascotaRepository,
            CitaRepository citaRepository, HistorialMedicoRepository historialMedicoRepository,
            PedidoRepository pedidoRepository, ProductoRepository productoRepository,
            NotificacionRepository notificacionRepository, PasswordEncoder passwordEncoder) {
        this.usuarioRepository = usuarioRepository;
        this.mascotaRepository = mascotaRepository;
        this.citaRepository = citaRepository;
        this.historialMedicoRepository = historialMedicoRepository;
        this.pedidoRepository = pedidoRepository;
        this.productoRepository = productoRepository;
        this.notificacionRepository = notificacionRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (usuarioRepository.existsByEmail(MARCADOR_EMAIL)) {
            log.info("Datos demo ya presentes; no se vuelven a sembrar.");
            return;
        }
        Usuario carlos = usuarioRepository.findByEmail("doctor@luaspets.com").orElse(null);
        Usuario lucio = usuarioRepository.findByEmail("lucio@gmail.com").orElse(null);
        Usuario adolfo = usuarioRepository.findByEmail("cliente@luaspets.com").orElse(null);
        Usuario admin = usuarioRepository.findByEmail("admin@luaspets.com").orElse(null);
        if (carlos == null || lucio == null || adolfo == null || admin == null) {
            log.warn("Faltan usuarios base de DataSeeder; se omiten los datos demo.");
            return;
        }

        LocalDate hoy = LocalDate.now();

        // ---------- Personal y clientes ----------
        Usuario valeria = usuario("Valeria", "Paredes", "valeria.paredes@luaspets.com", "987111222", Rol.DOCTOR, 120);
        Usuario maria = usuario("María", "Quispe", MARCADOR_EMAIL, "945123456", Rol.CLIENTE, 60);
        Usuario jorge = usuario("Jorge", "Huamán", "jorge.huaman@demo.luaspets.com", "956789123", Rol.CLIENTE, 35);
        Usuario lucia = usuario("Lucía", "Fernández", "lucia.fernandez@demo.luaspets.com", "923456789", Rol.CLIENTE, 12);
        Usuario diego = usuario("Diego", "Salazar", "diego.salazar@demo.luaspets.com", "934567812", Rol.CLIENTE, 2);

        // ---------- Mascotas ----------
        Mascota rocky = mascota(maria, "Rocky", "Perro", "Bulldog Francés", 4, "12.80", Sexo.MACHO,
                EstadoMascota.EN_TRATAMIENTO, "Alergia al polen (estacional)");
        Mascota nala = mascota(maria, "Nala", "Gato", "Persa", 6, "4.90", Sexo.HEMBRA, EstadoMascota.ACTIVO, null);
        Mascota toby = mascota(jorge, "Toby", "Perro", "Beagle", 2, "11.30", Sexo.MACHO, EstadoMascota.ACTIVO, null);
        Mascota kiwi = mascota(jorge, "Kiwi", "Ave", "Periquito australiano", 1, "0.04", Sexo.HEMBRA,
                EstadoMascota.ACTIVO, null);
        Mascota max = mascota(lucia, "Max", "Perro", "Labrador", 7, "31.20", Sexo.MACHO, EstadoMascota.ACTIVO,
                "Sensibilidad a la penicilina");
        Mascota kira = mascota(lucia, "Kira", "Gato", "Mestizo", 3, "3.70", Sexo.HEMBRA, EstadoMascota.ACTIVO, null);
        Mascota bruno = mascota(diego, "Bruno", "Perro", "Schnauzer", 5, "8.60", Sexo.MACHO, EstadoMascota.ACTIVO, null);
        Mascota luna = mascotaPorNombre(adolfo, "Luna");
        Mascota michi = mascotaPorNombre(adolfo, "Michi");

        // ---------- Agenda de HOY del doctor demo (Carlos) ----------
        Cita hoy0900 = cita(rocky, carlos, hoy, 9, 0, "Control de alergia", EstadoCita.ATENDIDA);
        historial(hoy0900, "Dermatitis alérgica estacional en remisión.",
                "Continuar antihistamínico y baños con shampoo hipoalergénico.",
                "Loratadina 5 mg — 1 tableta al día por 7 días",
                "Mejoría visible respecto al control anterior.", "12.80");
        Cita hoy1030 = cita(toby, carlos, hoy, 10, 30, "Vacuna antirrábica", EstadoCita.ATENDIDA);
        historial(hoy1030, "Paciente sano, apto para vacunación.", "Se aplicó vacuna antirrábica anual.",
                null, "Próxima dosis en 12 meses.", "11.30");
        cita(kira, carlos, hoy, 12, 0, "Desparasitación", EstadoCita.CONFIRMADA);
        if (michi != null) {
            cita(michi, carlos, hoy, 15, 0, "Control de dermatitis", EstadoCita.CONFIRMADA);
        }
        cita(max, carlos, hoy, 16, 30, "Dolor en la pata trasera", EstadoCita.PENDIENTE);
        cita(bruno, carlos, hoy, 18, 0, "Primera consulta", EstadoCita.PENDIENTE);

        // ---------- Próximos días ----------
        cita(nala, carlos, hoy.plusDays(1), 9, 30, "Limpieza dental", EstadoCita.CONFIRMADA);
        cita(toby, lucio, hoy.plusDays(1), 11, 0, "Control de peso", EstadoCita.PENDIENTE);
        cita(kiwi, valeria, hoy.plusDays(2), 10, 0, "Revisión de plumaje", EstadoCita.PENDIENTE);
        cita(rocky, carlos, hoy.plusDays(4), 17, 0, "Control de alergia", EstadoCita.PENDIENTE);
        cita(max, valeria, hoy.plusDays(6), 9, 0, "Radiografía de cadera", EstadoCita.CONFIRMADA);

        // ---------- Historial clínico pasado ----------
        Cita rockyPasada = cita(rocky, carlos, hoy.minusDays(21), 11, 0, "Picazón y enrojecimiento", EstadoCita.ATENDIDA);
        historial(rockyPasada, "Dermatitis alérgica por polen.", "Antihistamínico oral y control en 3 semanas.",
                "Loratadina 5 mg — 1 tableta al día por 14 días\nShampoo hipoalergénico — 2 baños por semana",
                "Evitar paseos en horas de mayor polen.", "13.10");
        Cita maxPasada = cita(max, lucio, hoy.minusDays(14), 16, 0, "Chequeo geriátrico", EstadoCita.ATENDIDA);
        historial(maxPasada, "Leve artrosis de cadera propia de la edad.", "Suplemento articular y ejercicio moderado.",
                "Condroitina + glucosamina — 1 tableta al día por 60 días",
                "Se recomienda radiografía de control.", "31.50");
        Cita nalaPasada = cita(nala, valeria, hoy.minusDays(9), 10, 30, "Vacuna triple felina", EstadoCita.ATENDIDA);
        historial(nalaPasada, "Paciente sana.", "Vacuna triple felina aplicada.", null,
                "Refuerzo anual.", "4.90");
        Cita kiraPasada = cita(kira, carlos, hoy.minusDays(5), 15, 30, "Vómitos ocasionales", EstadoCita.ATENDIDA);
        historial(kiraPasada, "Gastritis leve por cambio de alimento.", "Dieta blanda por 5 días.",
                "Omeprazol pediátrico — 1/4 tableta al día por 5 días", "Volver si persisten los síntomas.", "3.70");
        cita(bruno, lucio, hoy.minusDays(3), 12, 0, "Corte de uñas", EstadoCita.CANCELADA);

        // ---------- Pedidos ----------
        pedido(maria, hoy.minusDays(1), EstadoPedido.PENDIENTE, "Shampoo antipulgas", 2, "Pelota de goma", 1);
        pedido(jorge, hoy.minusDays(3), EstadoPedido.CONFIRMADO, "Alimento para perro adulto", 1, "Hueso de juguete", 2);
        pedido(lucia, hoy.minusDays(10), EstadoPedido.ENTREGADO, "Alimento para gato", 2, "Cortaúñas para mascotas", 1);
        pedido(adolfo, hoy.minusDays(2), EstadoPedido.CONFIRMADO, "Comedero doble de acero", 1, "Pelota de goma", 2);
        pedido(diego, hoy, EstadoPedido.PENDIENTE, "Collar ajustable", 1, null, 0);

        // ---------- Notificaciones ----------
        notificacion(carlos, TipoNotificacion.CITA_AGENDADA, "Nueva cita agendada",
                "Bruno (Diego Salazar) agendó una primera consulta para hoy a las 18:00.", "/doctor/citas", 1);
        notificacion(carlos, TipoNotificacion.CITA_AGENDADA, "Nueva cita agendada",
                "Max tiene una cita hoy a las 16:30. Motivo: Dolor en la pata trasera.", "/doctor/citas", 3);
        notificacion(admin, TipoNotificacion.PEDIDO_NUEVO, "Nuevo pedido",
                "Diego Salazar realizó un pedido de S/ 25.00.", "/admin/pedidos", 1);
        notificacion(admin, TipoNotificacion.CLIENTE_NUEVO, "Nuevo cliente registrado",
                "Diego Salazar creó una cuenta.", "/admin/mascotas", 2);
        notificacion(admin, TipoNotificacion.STOCK_BAJO, "Stock bajo",
                "Comedero doble de acero tiene pocas unidades disponibles.", "/admin/productos", 4);
        notificacion(adolfo, TipoNotificacion.PEDIDO_ESTADO, "Tu pedido fue confirmado",
                "Estamos preparando tu pedido. Te avisaremos cuando sea entregado.", "/cliente/pedidos", 6);

        notificacionRepository.save(Notificacion.builder()
                .destinatario(admin)
                .tipo(TipoNotificacion.CLIENTE_NUEVO)
                .titulo(TITULO_MARCA)
                .mensaje("La agenda, los clientes y los pedidos de demostración están listos para hoy.")
                .url("/admin/dashboard")
                .leida(true)
                .fechaCreacion(LocalDateTime.now())
                .build());

        log.info("Datos demo sembrados: 1 doctora, 4 clientes, 7 mascotas, agenda de hoy y pedidos.");
    }

    // ------------------------------------------------------------------ helpers

    private Usuario usuario(String nombre, String apellido, String email, String telefono, Rol rol, int diasAntiguedad) {
        Usuario u = usuarioRepository.findByEmail(email).orElseGet(Usuario::new);
        if (u.getId() != null) {
            return u;
        }
        u.setNombre(nombre);
        u.setApellido(apellido);
        u.setEmail(email);
        u.setTelefono(telefono);
        u.setPassword(passwordEncoder.encode(rol == Rol.DOCTOR ? "doctor123" : PASSWORD_DEMO));
        u.setRol(rol);
        u.setActivo(true);
        u.setFechaRegistro(LocalDateTime.now().minusDays(diasAntiguedad));
        return usuarioRepository.save(u);
    }

    private Mascota mascota(Usuario cliente, String nombre, String especie, String raza, int anios, String peso,
            Sexo sexo, EstadoMascota estado, String alergias) {
        Mascota m = new Mascota();
        m.setCliente(cliente);
        m.setNombre(nombre);
        m.setEspecie(especie);
        m.setRaza(raza);
        m.setFechaNacimiento(LocalDate.now().minusYears(anios).minusDays(nombre.length() * 17L));
        m.setPeso(new BigDecimal(peso));
        m.setSexo(sexo);
        m.setEstado(estado);
        m.setAlergias(alergias);
        return mascotaRepository.save(m);
    }

    private Mascota mascotaPorNombre(Usuario cliente, String nombre) {
        return mascotaRepository.findByClienteId(cliente.getId()).stream()
                .filter(m -> nombre.equals(m.getNombre())).findFirst().orElse(null);
    }

    private Cita cita(Mascota mascota, Usuario doctor, LocalDate dia, int hora, int minuto, String motivo,
            EstadoCita estado) {
        LocalDateTime fechaHora = LocalDateTime.of(dia, LocalTime.of(hora, minuto));
        Cita c = new Cita();
        c.setMascota(mascota);
        c.setDoctor(doctor);
        c.setFechaHora(fechaHora);
        c.setMotivo(motivo);
        c.setEstado(estado);
        c.setFechaCreacion(fechaHora.minusDays(3));
        return citaRepository.save(c);
    }

    private void historial(Cita cita, String diagnostico, String tratamiento, String medicamentos,
            String observaciones, String peso) {
        HistorialMedico h = new HistorialMedico();
        h.setCita(cita);
        h.setDiagnostico(diagnostico);
        h.setTratamiento(tratamiento);
        h.setMedicamentos(medicamentos);
        h.setObservaciones(observaciones);
        h.setFecha(cita.getFechaHora());
        h.setPesoRegistrado(new BigDecimal(peso));
        historialMedicoRepository.save(h);
    }

    private void pedido(Usuario cliente, LocalDate dia, EstadoPedido estado, String producto1, int cantidad1,
            String producto2, int cantidad2) {
        Pedido pedido = new Pedido();
        pedido.setCliente(cliente);
        pedido.setFecha(LocalDateTime.of(dia, LocalTime.of(10, 15)));
        pedido.setEstado(estado);
        agregarDetalle(pedido, producto1, cantidad1);
        if (producto2 != null) {
            agregarDetalle(pedido, producto2, cantidad2);
        }
        if (pedido.getDetalles().isEmpty()) {
            return;
        }
        pedido.setTotal(pedido.getDetalles().stream().map(DetallePedido::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        pedidoRepository.save(pedido);
    }

    private void agregarDetalle(Pedido pedido, String nombreProducto, int cantidad) {
        Producto producto = productoRepository.findByNombreContainingIgnoreCaseAndActivoTrue(nombreProducto)
                .stream().findFirst().orElse(null);
        if (producto == null) {
            return;
        }
        DetallePedido detalle = new DetallePedido();
        detalle.setPedido(pedido);
        detalle.setProducto(producto);
        detalle.setCantidad(cantidad);
        detalle.setPrecioUnitario(producto.getPrecio());
        pedido.getDetalles().add(detalle);
    }

    private void notificacion(Usuario destinatario, TipoNotificacion tipo, String titulo, String mensaje, String url,
            int horasAtras) {
        notificacionRepository.save(Notificacion.builder()
                .destinatario(destinatario)
                .tipo(tipo)
                .titulo(titulo)
                .mensaje(mensaje)
                .url(url)
                .leida(false)
                .fechaCreacion(LocalDateTime.now().minusHours(horasAtras))
                .build());
    }
}
