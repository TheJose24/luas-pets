package com.luaspets.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.luaspets.exception.BusinessException;
import com.luaspets.exception.ResourceNotFoundException;
import com.luaspets.model.Cita;
import com.luaspets.model.EstadoCita;
import com.luaspets.model.EstadoMascota;
import com.luaspets.model.Mascota;
import com.luaspets.model.Rol;
import com.luaspets.model.TipoNotificacion;
import com.luaspets.model.Usuario;
import com.luaspets.repository.CitaRepository;
import com.luaspets.repository.MascotaRepository;
import com.luaspets.repository.UsuarioRepository;

@Service
public class CitaService {

    private static final Logger log = LoggerFactory.getLogger(CitaService.class);
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private static final LocalTime HORA_APERTURA = LocalTime.of(8, 0);
    private static final LocalTime HORA_CIERRE = LocalTime.of(20, 0);
    private static final long HORAS_ANTICIPACION_MINIMA = 24;
    public static final long MESES_ANTICIPACION_MAXIMA = 6;
    public static final int MINUTOS_POR_TURNO = 30;
    public static final int LONGITUD_MAXIMA_MOTIVO = 255;
    public static final int LONGITUD_MINIMA_MOTIVO_CANCELACION = 5;
    public static final String MOTIVO_NO_ASISTIO = "El paciente no asistió";

    // Primer y ultimo turno que ofrece el selector de horarios: una cita dura
    // un turno de 30 minutos, asi que la ultima empieza a las 19:30 para
    // terminar a la hora de cierre.
    private static final LocalTime PRIMER_TURNO = HORA_APERTURA;
    private static final LocalTime ULTIMO_TURNO = LocalTime.of(19, 30);
    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm");

    /** Un turno del selector de horarios: motivo es null cuando el turno esta libre. */
    public record HorarioDisponible(String hora, boolean disponible, String motivo) {
    }

    private final CitaRepository citaRepository;
    private final MascotaRepository mascotaRepository;
    private final UsuarioRepository usuarioRepository;
    private final NotificacionService notificacionService;

    public CitaService(CitaRepository citaRepository, MascotaRepository mascotaRepository,
            UsuarioRepository usuarioRepository, NotificacionService notificacionService) {
        this.citaRepository = citaRepository;
        this.mascotaRepository = mascotaRepository;
        this.usuarioRepository = usuarioRepository;
        this.notificacionService = notificacionService;
    }

    @Transactional
    public Cita agendarCita(Cita cita) {
        Mascota mascota = mascotaRepository.findById(cita.getMascota().getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Mascota no encontrada con id: " + cita.getMascota().getId()));
        Usuario doctor = usuarioRepository.findById(cita.getDoctor().getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Doctor no encontrado con id: " + cita.getDoctor().getId()));

        if (doctor.getRol() != Rol.DOCTOR || !Boolean.TRUE.equals(doctor.getActivo())) {
            throw new BusinessException("El doctor seleccionado no está disponible");
        }
        if (mascota.getEstado() == EstadoMascota.INACTIVO) {
            throw new BusinessException("No se pueden agendar citas para una mascota inactiva");
        }
        validarMotivo(cita.getMotivo());
        validarHorario(cita.getFechaHora());

        if (citaRepository.existsByDoctorIdAndFechaHoraAndEstadoNot(doctor.getId(), cita.getFechaHora(),
                EstadoCita.CANCELADA)) {
            throw new BusinessException("El doctor ya tiene una cita agendada en ese horario");
        }

        cita.setMascota(mascota);
        cita.setDoctor(doctor);
        cita.setEstado(EstadoCita.PENDIENTE);
        cita.setFechaCreacion(LocalDateTime.now());
        Cita guardada = citaRepository.save(cita);

        // La generacion de notificaciones nunca debe hacer fallar una operacion de
        // negocio ya completada: se envuelve en try/catch y solo se registra el
        // error, tal como en el resto de metodos de este servicio.
        try {
            notificacionService.crear(doctor, TipoNotificacion.CITA_AGENDADA, "Nueva cita agendada",
                    mascota.getNombre() + " tiene una cita el " + guardada.getFechaHora().format(FORMATO_FECHA)
                            + ". Motivo: " + guardada.getMotivo(),
                    "/doctor/citas");
        } catch (Exception e) {
            log.error("No se pudo notificar al doctor {} sobre la cita agendada {}", doctor.getId(),
                    guardada.getId(), e);
        }

        return guardada;
    }

    @Transactional
    public Cita reprogramarCita(Long citaId, LocalDateTime nuevaFechaHora) {
        Cita cita = buscarPorId(citaId);
        if (cita.getEstado() != EstadoCita.PENDIENTE && cita.getEstado() != EstadoCita.CONFIRMADA) {
            throw new BusinessException("Solo se pueden reprogramar citas pendientes o confirmadas");
        }
        validarHorario(nuevaFechaHora);
        boolean ocupado = citaRepository
                .findByDoctorIdAndFechaHoraAndEstadoNot(cita.getDoctor().getId(), nuevaFechaHora, EstadoCita.CANCELADA)
                .stream()
                .anyMatch(c -> !c.getId().equals(citaId));
        if (ocupado) {
            throw new BusinessException("El doctor ya tiene una cita agendada en ese horario");
        }
        cita.setFechaHora(nuevaFechaHora);
        // Una cita confirmada que cambia de horario vuelve a quedar pendiente:
        // el doctor confirmo el horario anterior, no el nuevo.
        cita.setEstado(EstadoCita.PENDIENTE);
        Cita guardada = citaRepository.save(cita);

        try {
            notificacionService.crear(guardada.getDoctor(), TipoNotificacion.CITA_REPROGRAMADA, "Cita reprogramada",
                    "La cita de " + guardada.getMascota().getNombre() + " se movió al "
                            + guardada.getFechaHora().format(FORMATO_FECHA) + ".",
                    "/doctor/citas");
        } catch (Exception e) {
            log.error("No se pudo notificar al doctor sobre la reprogramacion de la cita {}", guardada.getId(), e);
        }

        return guardada;
    }

    @Transactional
    public Cita confirmarCita(Long citaId) {
        Cita cita = buscarPorId(citaId);
        if (cita.getEstado() != EstadoCita.PENDIENTE) {
            throw new BusinessException("Solo se pueden confirmar citas pendientes");
        }
        cita.setEstado(EstadoCita.CONFIRMADA);
        Cita guardada = citaRepository.save(cita);

        try {
            notificacionService.crear(guardada.getMascota().getCliente(), TipoNotificacion.CITA_CONFIRMADA,
                    "Tu cita fue confirmada",
                    "La cita de " + guardada.getMascota().getNombre() + " del "
                            + guardada.getFechaHora().format(FORMATO_FECHA) + " ha sido confirmada.",
                    "/cliente/citas");
        } catch (Exception e) {
            log.error("No se pudo notificar al cliente sobre la confirmacion de la cita {}", guardada.getId(), e);
        }

        return guardada;
    }

    @Transactional
    public Cita cancelarCita(Long citaId) {
        Cita cita = buscarPorId(citaId);
        if (cita.getEstado() == EstadoCita.ATENDIDA) {
            throw new BusinessException("No se puede cancelar una cita ya atendida");
        }
        if (cita.getEstado() == EstadoCita.CANCELADA) {
            throw new BusinessException("La cita ya está cancelada");
        }
        cita.setEstado(EstadoCita.CANCELADA);
        Cita guardada = citaRepository.save(cita);

        try {
            notificacionService.crear(guardada.getDoctor(), TipoNotificacion.CITA_CANCELADA, "Cita cancelada",
                    "Se canceló la cita de " + guardada.getMascota().getNombre() + " del "
                            + guardada.getFechaHora().format(FORMATO_FECHA) + ".",
                    "/doctor/citas");
        } catch (Exception e) {
            log.error("No se pudo notificar al doctor sobre la cancelacion de la cita {}", guardada.getId(), e);
        }

        return guardada;
    }

    /**
     * Turnos de 30 minutos (08:00-19:30) de un doctor para un dia, marcando
     * como no disponibles los ocupados por otra cita activa (la misma regla
     * que agendarCita/reprogramarCita: cualquier estado salvo CANCELADA), los
     * que no respetan las 24 horas de anticipacion y los que pasan del plazo
     * maximo. excluirCitaId permite que, al reprogramar, el horario actual de
     * la propia cita no cuente como ocupado.
     */
    @Transactional(readOnly = true)
    public List<HorarioDisponible> consultarDisponibilidad(Long doctorId, LocalDate fecha, Long excluirCitaId) {
        Usuario doctor = usuarioRepository.findById(doctorId)
                .filter(u -> u.getRol() == Rol.DOCTOR && Boolean.TRUE.equals(u.getActivo()))
                .orElseThrow(() -> new BusinessException("El doctor seleccionado no está disponible"));
        if (fecha == null) {
            throw new BusinessException("Debes indicar una fecha");
        }

        Set<LocalDateTime> ocupados = citaRepository
                .buscarEnRangoPorDoctorConFiltros(doctor.getId(), fecha.atStartOfDay(),
                        fecha.atTime(LocalTime.MAX), null, null)
                .stream()
                .filter(c -> c.getEstado() != EstadoCita.CANCELADA)
                .filter(c -> excluirCitaId == null || !c.getId().equals(excluirCitaId))
                .map(Cita::getFechaHora)
                .collect(Collectors.toSet());

        LocalDateTime ahora = LocalDateTime.now();
        LocalDateTime minimo = ahora.plusHours(HORAS_ANTICIPACION_MINIMA);
        LocalDateTime maximo = ahora.plusMonths(MESES_ANTICIPACION_MAXIMA);

        List<HorarioDisponible> horarios = new ArrayList<>();
        for (LocalTime hora = PRIMER_TURNO; !hora.isAfter(ULTIMO_TURNO); hora = hora.plusMinutes(MINUTOS_POR_TURNO)) {
            LocalDateTime turno = fecha.atTime(hora);
            String motivo = null;
            if (turno.isBefore(minimo)) {
                motivo = "Pasado";
            } else if (turno.isAfter(maximo)) {
                motivo = "Fuera de plazo";
            } else if (ocupados.contains(turno)) {
                motivo = "Ocupado";
            }
            horarios.add(new HorarioDisponible(hora.format(FORMATO_HORA), motivo == null, motivo));
        }
        return horarios;
    }

    /**
     * Cancelacion hecha por el doctor o el administrador: exige un motivo,
     * que se envia al cliente en la notificacion.
     */
    @Transactional
    public Cita cancelarPorPersonal(Long citaId, String motivoCancelacion) {
        Cita cita = buscarPorId(citaId);
        validarCancelablePorPersonal(cita);
        String motivo = motivoCancelacion == null ? "" : motivoCancelacion.trim();
        if (motivo.length() < LONGITUD_MINIMA_MOTIVO_CANCELACION || motivo.length() > LONGITUD_MAXIMA_MOTIVO) {
            throw new BusinessException("El motivo de la cancelación debe tener entre "
                    + LONGITUD_MINIMA_MOTIVO_CANCELACION + " y " + LONGITUD_MAXIMA_MOTIVO + " caracteres");
        }
        return cancelarYNotificarCliente(cita, "Tu cita fue cancelada", motivo);
    }

    /**
     * El paciente no se presento: la cita (ya vencida) se cierra como
     * CANCELADA con un motivo fijo, sin necesitar un estado nuevo.
     */
    @Transactional
    public Cita marcarNoAsistio(Long citaId) {
        Cita cita = buscarPorId(citaId);
        validarCancelablePorPersonal(cita);
        if (!cita.getFechaHora().isBefore(LocalDateTime.now())) {
            throw new BusinessException("Solo puedes marcar como no asistida una cita cuya hora ya pasó");
        }
        return cancelarYNotificarCliente(cita, "Registramos tu inasistencia", MOTIVO_NO_ASISTIO);
    }

    private void validarCancelablePorPersonal(Cita cita) {
        if (cita.getEstado() != EstadoCita.PENDIENTE && cita.getEstado() != EstadoCita.CONFIRMADA) {
            throw new BusinessException("Solo se pueden cancelar citas pendientes o confirmadas");
        }
    }

    private Cita cancelarYNotificarCliente(Cita cita, String titulo, String motivo) {
        cita.setEstado(EstadoCita.CANCELADA);
        Cita guardada = citaRepository.save(cita);

        try {
            notificacionService.crear(guardada.getMascota().getCliente(), TipoNotificacion.CITA_CANCELADA, titulo,
                    "La cita de " + guardada.getMascota().getNombre() + " del "
                            + guardada.getFechaHora().format(FORMATO_FECHA) + " fue cancelada. Motivo: " + motivo,
                    "/cliente/citas");
        } catch (Exception e) {
            log.error("No se pudo notificar al cliente sobre la cancelacion de la cita {}", guardada.getId(), e);
        }

        return guardada;
    }

    @Transactional
    public Cita marcarComoAtendida(Long citaId) {
        Cita cita = buscarPorId(citaId);
        validarAtendible(cita);
        cita.setEstado(EstadoCita.ATENDIDA);
        return citaRepository.save(cita);
    }

    public List<Cita> listarPorCliente(Long clienteId) {
        return citaRepository.findByMascotaClienteIdOrderByFechaHoraDesc(clienteId);
    }

    public List<Cita> listarPorMascota(Long mascotaId) {
        return citaRepository.findByMascotaIdOrderByFechaHoraDesc(mascotaId);
    }

    public Cita buscarPorId(Long id) {
        return citaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cita no encontrada con id: " + id));
    }

    // Solo una cita activa (pendiente o confirmada) puede atenderse: una
    // cancelada o ya atendida no debe recibir un historial medico.
    public void validarAtendible(Cita cita) {
        if (cita.getEstado() != EstadoCita.PENDIENTE && cita.getEstado() != EstadoCita.CONFIRMADA) {
            throw new BusinessException("Solo se pueden atender citas pendientes o confirmadas");
        }
    }

    private void validarMotivo(String motivo) {
        if (motivo == null || motivo.isBlank()) {
            throw new BusinessException("Debes indicar el motivo de la cita");
        }
        if (motivo.length() > LONGITUD_MAXIMA_MOTIVO) {
            throw new BusinessException("El motivo no puede superar los " + LONGITUD_MAXIMA_MOTIVO + " caracteres");
        }
    }

    // Se aplica solo al agendar y reprogramar (crear/mover una cita hacia un
    // horario nuevo). NO se aplica a confirmar, cancelar ni marcar como
    // atendida: esas operan sobre citas ya existentes, y pueden referirse a
    // fechas pasadas (por ejemplo, atender una cita de hace 10 minutos) sin
    // que eso sea un error.
    private void validarHorario(LocalDateTime fechaHora) {
        if (fechaHora == null) {
            throw new BusinessException("Debes indicar la fecha y hora de la cita");
        }
        LocalDateTime ahora = LocalDateTime.now();
        if (fechaHora.isBefore(ahora.plusHours(HORAS_ANTICIPACION_MINIMA))) {
            throw new BusinessException("Las citas deben agendarse con al menos 24 horas de anticipación");
        }
        if (fechaHora.isAfter(ahora.plusMonths(MESES_ANTICIPACION_MAXIMA))) {
            throw new BusinessException(
                    "Las citas solo pueden agendarse con hasta " + MESES_ANTICIPACION_MAXIMA + " meses de anticipación");
        }
        LocalTime hora = fechaHora.toLocalTime();
        if (hora.isBefore(HORA_APERTURA) || hora.isAfter(HORA_CIERRE)) {
            throw new BusinessException("El horario de atención es de 08:00 a 20:00");
        }
        // Grilla de turnos de 30 minutos: asi la comprobacion de "doctor ocupado"
        // por hora exacta equivale a comprobar que dos citas no se solapan.
        if (hora.getMinute() % MINUTOS_POR_TURNO != 0 || hora.getSecond() != 0 || hora.getNano() != 0) {
            throw new BusinessException("Las citas se agendan en intervalos de 30 minutos (por ejemplo 10:00 o 10:30)");
        }
    }
}
