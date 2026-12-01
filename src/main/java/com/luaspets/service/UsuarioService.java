package com.luaspets.service;

import jakarta.persistence.PersistenceContext;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.luaspets.exception.BusinessException;
import com.luaspets.exception.ResourceNotFoundException;
import com.luaspets.model.Rol;
import com.luaspets.model.TipoNotificacion;
import com.luaspets.model.Usuario;
import com.luaspets.repository.UsuarioRepository;

@Service
public class UsuarioService {

    private static final Logger log = LoggerFactory.getLogger(UsuarioService.class);

    @PersistenceContext
    private EntityManager entityManager;
    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final NotificacionService notificacionService;

    public UsuarioService(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder,
            NotificacionService notificacionService) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.notificacionService = notificacionService;
    }

    @Transactional
    public Usuario registrarCliente(Usuario usuario) {
        if (usuarioRepository.existsByEmail(usuario.getEmail())) {
            throw new BusinessException("El email ya está registrado");
        }
        usuario.setId(null);
        usuario.setTwoFactorEnabled(false);
        usuario.setTwoFactorSecret(null);
        usuario.setTwoFactorLastCounter(null);
        usuario.setSecurityVersion(0);
        usuario.setRecoveryCodeHashes(new ArrayList<>());
        usuario.setRol(Rol.CLIENTE);
        usuario.setActivo(true);
        usuario.setFechaRegistro(LocalDateTime.now());
        usuario.setPassword(passwordEncoder.encode(usuario.getPassword()));
        Usuario guardado = usuarioRepository.save(usuario);

        try {
            notificacionService.notificarAdmins(TipoNotificacion.CLIENTE_NUEVO, "Nuevo cliente registrado",
                    guardado.getNombre() + " " + guardado.getApellido() + " creó una cuenta.",
                    "/admin/clientes");
        } catch (Exception e) {
            log.error("No se pudo notificar a los admins sobre el nuevo cliente {}", guardado.getId(), e);
        }

        return guardado;
    }

    public Usuario buscarPorId(Long id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con id: " + id));
    }

    public List<Usuario> listarDoctoresActivos() {
        return usuarioRepository.findByRolAndActivoTrue(Rol.DOCTOR);
    }

    public List<Usuario> listarPorRol(Rol rol) {
        return usuarioRepository.findByRol(rol);
    }

    @Transactional
    public Usuario crearDoctor(Usuario doctor) {
        if (usuarioRepository.existsByEmail(doctor.getEmail())) {
            throw new BusinessException("El email ya está registrado");
        }
        doctor.setId(null);
        doctor.setTwoFactorEnabled(false);
        doctor.setTwoFactorSecret(null);
        doctor.setTwoFactorLastCounter(null);
        doctor.setSecurityVersion(0);
        doctor.setRecoveryCodeHashes(new ArrayList<>());
        doctor.setRol(Rol.DOCTOR);
        doctor.setActivo(true);
        doctor.setFechaRegistro(LocalDateTime.now());
        doctor.setPassword(passwordEncoder.encode(doctor.getPassword()));
        return usuarioRepository.save(doctor);
    }

    @Transactional
    public void desactivarUsuario(Long id) {
        Usuario usuario = usuarioRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con id: " + id));
        usuario.setActivo(false);
        usuarioRepository.save(usuario);
    }

    @Transactional
    public void activarUsuario(Long id) {
        Usuario usuario = usuarioRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con id: " + id));
        usuario.setActivo(true);
        usuarioRepository.save(usuario);
    }

    @Transactional
    public Usuario actualizarPerfil(Long usuarioId, String nombre, String apellido, String telefono) {
        Usuario usuario = usuarioRepository.findByIdForUpdate(usuarioId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con id: " + usuarioId));

        if (nombre == null || nombre.isBlank() || apellido == null || apellido.isBlank()) {
            throw new BusinessException("El nombre y el apellido son obligatorios");
        }

        // Solo estos tres campos: email, password, rol, activo y fechaRegistro
        // nunca se tocan desde el perfil del propio usuario.
        usuario.setNombre(nombre);
        usuario.setApellido(apellido);
        usuario.setTelefono(telefono);
        return usuarioRepository.save(usuario);
    }

    @Transactional
    public Usuario cambiarPassword(Long usuarioId, String passwordActual, String passwordNueva,
            String passwordConfirmacion) {
        Usuario usuario = usuarioRepository.findByIdForUpdate(usuarioId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con id: " + usuarioId));

        entityManager.refresh(usuario, LockModeType.PESSIMISTIC_WRITE);
        if (!passwordEncoder.matches(passwordActual, usuario.getPassword())) {
            throw new BusinessException("La contraseña actual no es correcta");
        }
        if (passwordNueva == null || passwordNueva.length() < 8) {
            throw new BusinessException("La nueva contraseña debe tener al menos 8 caracteres");
        }
        if (!passwordNueva.equals(passwordConfirmacion)) {
            throw new BusinessException("Las contraseñas nuevas no coinciden");
        }
        if (passwordNueva.equals(passwordActual)) {
            throw new BusinessException("La nueva contraseña debe ser diferente a la actual");
        }

        usuario.setSecurityVersion(usuario.getSecurityVersion() + 1);
        usuario.setPassword(passwordEncoder.encode(passwordNueva));
        // La entidad bloqueada ya esta gestionada; Hibernate persiste ambos cambios
        // al cerrar la transaccion sin volver a fusionar sus colecciones.
        return usuario;
    }

    /**
     * Edicion de un doctor desde el panel admin: solo nombre, apellido y
     * telefono. El email nunca cambia; la contraseña solo si se envia una
     * nueva (vacia = conservar la actual). Cambiarla incrementa securityVersion
     * para cerrar las sesiones abiertas del doctor.
     */
    @Transactional
    public Usuario actualizarDoctor(Long doctorId, String nombre, String apellido, String telefono,
            String passwordNueva) {
        Usuario doctor = usuarioRepository.findById(doctorId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor no encontrado con id: " + doctorId));
        if (doctor.getRol() != Rol.DOCTOR) {
            throw new ResourceNotFoundException("Doctor no encontrado con id: " + doctorId);
        }
        if (nombre == null || nombre.isBlank() || apellido == null || apellido.isBlank()) {
            throw new BusinessException("El nombre y el apellido son obligatorios");
        }
        String telefonoLimpio = telefono == null ? "" : telefono.replaceAll("\\D", "");
        if (!telefonoLimpio.isEmpty() && telefonoLimpio.length() != 9) {
            throw new BusinessException("El teléfono debe tener 9 dígitos");
        }
        doctor.setNombre(nombre.trim());
        doctor.setApellido(apellido.trim());
        doctor.setTelefono(telefonoLimpio.isEmpty() ? null : telefonoLimpio);
        if (passwordNueva != null && !passwordNueva.isEmpty()) {
            if (passwordNueva.length() < 8) {
                throw new BusinessException("La contraseña debe tener al menos 8 caracteres");
            }
            doctor.setPassword(passwordEncoder.encode(passwordNueva));
            doctor.setSecurityVersion(doctor.getSecurityVersion() + 1);
        }
        return usuarioRepository.save(doctor);
    }

    /**
     * Restablecimiento asistido por el personal (no hay correo saliente): genera
     * una contraseña temporal aleatoria de 10 caracteres, la guarda cifrada y
     * la devuelve UNA sola vez para mostrarla al admin. Incrementa
     * securityVersion, lo que invalida las sesiones abiertas del usuario (ver
     * MfaGuardFilter). Solo aplica a clientes y doctores, nunca a otro admin.
     */
    @Transactional
    public String restablecerPassword(Long usuarioId, Rol rolEsperado) {
        Usuario usuario = usuarioRepository.findByIdForUpdate(usuarioId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con id: " + usuarioId));
        if (rolEsperado == Rol.ADMIN || usuario.getRol() != rolEsperado) {
            throw new BusinessException("Solo se puede restablecer la contraseña de clientes y doctores");
        }
        String temporal = generarPasswordTemporal();
        usuario.setPassword(passwordEncoder.encode(temporal));
        usuario.setSecurityVersion(usuario.getSecurityVersion() + 1);
        return temporal;
    }

    // Sin caracteres ambiguos (0/O, 1/l/I) para dictarla en voz alta en el stand.
    private static final String ALFABETO_TEMPORAL = "ABCDEFGHJKMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private String generarPasswordTemporal() {
        StringBuilder sb = new StringBuilder(10);
        for (int i = 0; i < 10; i++) {
            sb.append(ALFABETO_TEMPORAL.charAt(RANDOM.nextInt(ALFABETO_TEMPORAL.length())));
        }
        return sb.toString();
    }
}
