package com.luaspets.config;

import java.time.LocalDate;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.luaspets.model.Rol;
import com.luaspets.model.Usuario;
import com.luaspets.repository.CitaRepository;
import com.luaspets.repository.DetallePedidoRepository;
import com.luaspets.repository.HistorialMedicoRepository;
import com.luaspets.repository.MascotaRepository;
import com.luaspets.repository.NotificacionRepository;
import com.luaspets.repository.PedidoRepository;
import com.luaspets.repository.ProductoRepository;
import com.luaspets.repository.UsuarioRepository;

/**
 * Deja la base lista para una demostración en vivo: borra clientes, mascotas,
 * citas, historiales, pedidos, notificaciones y productos para que
 * {@link DataSeeder} y {@link DemoDataSeeder} los vuelvan a sembrar con fechas
 * relativas a HOY. Conserva admin y doctores (y su 2FA ya configurado).
 *
 * DESTRUCTIVO: solo se activa con {@code luaspets.demo.reset=true}
 * (variable DEMO_RESET). Como máximo se ejecuta UNA vez por día: si
 * {@link DemoDataSeeder} ya dejó hoy su marca (notificación al admin), los
 * reinicios posteriores no vuelven a borrar las cuentas creadas por visitantes.
 */
@Component
@Order(0)
@ConditionalOnProperty(name = "luaspets.demo.reset", havingValue = "true")
public class DemoResetRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoResetRunner.class);

    private final NotificacionRepository notificacionRepository;
    private final HistorialMedicoRepository historialMedicoRepository;
    private final CitaRepository citaRepository;
    private final DetallePedidoRepository detallePedidoRepository;
    private final PedidoRepository pedidoRepository;
    private final MascotaRepository mascotaRepository;
    private final ProductoRepository productoRepository;
    private final UsuarioRepository usuarioRepository;

    public DemoResetRunner(NotificacionRepository notificacionRepository,
            HistorialMedicoRepository historialMedicoRepository, CitaRepository citaRepository,
            DetallePedidoRepository detallePedidoRepository, PedidoRepository pedidoRepository,
            MascotaRepository mascotaRepository, ProductoRepository productoRepository,
            UsuarioRepository usuarioRepository) {
        this.notificacionRepository = notificacionRepository;
        this.historialMedicoRepository = historialMedicoRepository;
        this.citaRepository = citaRepository;
        this.detallePedidoRepository = detallePedidoRepository;
        this.pedidoRepository = pedidoRepository;
        this.mascotaRepository = mascotaRepository;
        this.productoRepository = productoRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (yaSeReinicioHoy()) {
            log.info("DEMO_RESET omitido: los datos demo ya se reiniciaron hoy.");
            return;
        }
        log.warn("DEMO_RESET activo: se borran clientes, mascotas, citas, pedidos, notificaciones y productos.");
        // Orden de borrado respetando claves foráneas.
        notificacionRepository.deleteAllInBatch();
        historialMedicoRepository.deleteAllInBatch();
        citaRepository.deleteAllInBatch();
        detallePedidoRepository.deleteAllInBatch();
        pedidoRepository.deleteAllInBatch();
        mascotaRepository.deleteAllInBatch();
        productoRepository.deleteAllInBatch();
        // deleteAll (no batch) para que JPA limpie también la tabla de códigos de recuperación.
        List<Usuario> clientes = usuarioRepository.findByRol(Rol.CLIENTE);
        usuarioRepository.deleteAll(clientes);
        log.warn("DEMO_RESET completado: {} clientes eliminados. Recuerda quitar DEMO_RESET tras este arranque.",
                clientes.size());
    }

    private boolean yaSeReinicioHoy() {
        LocalDate hoy = LocalDate.now();
        return notificacionRepository.findAll().stream()
                .anyMatch(n -> DemoDataSeeder.TITULO_MARCA.equals(n.getTitulo())
                        && n.getFechaCreacion() != null
                        && n.getFechaCreacion().toLocalDate().equals(hoy));
    }
}
