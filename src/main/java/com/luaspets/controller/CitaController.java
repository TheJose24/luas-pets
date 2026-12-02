package com.luaspets.controller;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.luaspets.exception.BusinessException;
import com.luaspets.model.Cita;
import com.luaspets.model.Mascota;
import com.luaspets.model.Rol;
import com.luaspets.model.Usuario;
import com.luaspets.security.CustomUserDetails;
import com.luaspets.service.CitaService;
import com.luaspets.service.MascotaService;
import com.luaspets.service.UsuarioService;

@Controller
@RequestMapping("/cliente/citas")
public class CitaController {

    private static final DateTimeFormatter DATETIME_LOCAL_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
    private static final long HORAS_ANTICIPACION_MINIMA = 24;
    private static final long MESES_ANTICIPACION_MAXIMA = CitaService.MESES_ANTICIPACION_MAXIMA;

    private final CitaService citaService;
    private final MascotaService mascotaService;
    private final UsuarioService usuarioService;

    public CitaController(CitaService citaService, MascotaService mascotaService, UsuarioService usuarioService) {
        this.citaService = citaService;
        this.mascotaService = mascotaService;
        this.usuarioService = usuarioService;
    }

    @GetMapping("")
    public String listar(@AuthenticationPrincipal CustomUserDetails userDetails, Model model) {
        Long clienteId = userDetails.getUsuario().getId();
        model.addAttribute("citas", citaService.listarPorCliente(clienteId));
        return "cliente/citas/lista";
    }

    @GetMapping("/nueva")
    public String nuevaForm(@RequestParam(required = false) Long mascotaId,
            @AuthenticationPrincipal CustomUserDetails userDetails, Model model) {
        Long clienteId = userDetails.getUsuario().getId();
        List<Mascota> mascotas = mascotaService.listarPorCliente(clienteId);
        model.addAttribute("mascotas", mascotas);
        // ?mascotaId=X (desde el perfil de la mascota) preselecciona esa mascota,
        // solo si es del cliente y si no hay datos conservados tras un error.
        if (mascotaId != null && model.getAttribute("formMascotaId") == null
                && mascotas.stream().anyMatch(m -> m.getId().equals(mascotaId))) {
            model.addAttribute("formMascotaId", mascotaId);
        }
        model.addAttribute("doctores", usuarioService.listarDoctoresActivos());
        agregarLimitesDeFecha(model);
        return "cliente/citas/formulario";
    }

    @PostMapping("/nueva")
    public String nueva(@RequestParam Long mascotaId, @RequestParam Long doctorId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fechaHora,
            @RequestParam String motivo, @AuthenticationPrincipal CustomUserDetails userDetails,
            RedirectAttributes redirectAttributes) {
        Long clienteId = userDetails.getUsuario().getId();
        Mascota mascota = mascotaService.buscarPorId(mascotaId);
        if (!mascota.getCliente().getId().equals(clienteId)) {
            throw new AccessDeniedException("La mascota no pertenece al cliente logueado");
        }
        Usuario doctor = usuarioService.buscarPorId(doctorId);
        if (doctor.getRol() != Rol.DOCTOR) {
            redirectAttributes.addFlashAttribute("error", "El doctor seleccionado no es válido");
            conservarDatosFormulario(redirectAttributes, mascotaId, null, fechaHora, motivo);
            return "redirect:/cliente/citas/nueva";
        }

        Cita cita = new Cita();
        cita.setMascota(mascota);
        cita.setDoctor(doctor);
        cita.setFechaHora(fechaHora);
        cita.setMotivo(motivo);

        try {
            citaService.agendarCita(cita);
        } catch (BusinessException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            conservarDatosFormulario(redirectAttributes, mascotaId, doctorId, fechaHora, motivo);
            return "redirect:/cliente/citas/nueva";
        }
        return "redirect:/cliente/citas?exito";
    }

    /** Tras un error de validación, devuelve lo que el usuario ya había llenado. */
    private void conservarDatosFormulario(RedirectAttributes redirectAttributes, Long mascotaId, Long doctorId,
            LocalDateTime fechaHora, String motivo) {
        redirectAttributes.addFlashAttribute("formMascotaId", mascotaId);
        redirectAttributes.addFlashAttribute("formDoctorId", doctorId);
        redirectAttributes.addFlashAttribute("formFechaHora",
                fechaHora == null ? null : fechaHora.withSecond(0).withNano(0).toString());
        redirectAttributes.addFlashAttribute("formMotivo", motivo);
    }

    @GetMapping("/{id}/reprogramar")
    public String reprogramarForm(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails userDetails,
            Model model) {
        Cita cita = citaService.buscarPorId(id);
        validarPropietario(cita, userDetails);
        model.addAttribute("cita", cita);
        agregarLimitesDeFecha(model);
        return "cliente/citas/reprogramar";
    }

    @PostMapping("/{id}/reprogramar")
    public String reprogramar(@PathVariable Long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime nuevaFechaHora,
            @AuthenticationPrincipal CustomUserDetails userDetails, RedirectAttributes redirectAttributes) {
        Cita cita = citaService.buscarPorId(id);
        validarPropietario(cita, userDetails);

        try {
            citaService.reprogramarCita(id, nuevaFechaHora);
        } catch (BusinessException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/cliente/citas/" + id + "/reprogramar";
        }
        return "redirect:/cliente/citas?reprogramada";
    }

    @PostMapping("/{id}/cancelar")
    public String cancelar(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails userDetails,
            RedirectAttributes redirectAttributes) {
        Cita cita = citaService.buscarPorId(id);
        validarPropietario(cita, userDetails);

        try {
            citaService.cancelarCita(id);
        } catch (BusinessException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cliente/citas";
    }

    private void agregarLimitesDeFecha(Model model) {
        LocalDateTime ahora = LocalDateTime.now();
        // El step="1800" del input datetime-local se cuenta desde "min", asi que
        // el minimo se redondea hacia arriba al siguiente turno de 30 minutos
        // para que el selector ofrezca solo horas de la grilla (:00 y :30).
        LocalDateTime minimo = ahora.plusHours(HORAS_ANTICIPACION_MINIMA).truncatedTo(ChronoUnit.MINUTES);
        int resto = minimo.getMinute() % CitaService.MINUTOS_POR_TURNO;
        if (resto != 0) {
            minimo = minimo.plusMinutes(CitaService.MINUTOS_POR_TURNO - resto);
        }
        model.addAttribute("minFechaHora", minimo.format(DATETIME_LOCAL_FORMAT));
        LocalDateTime maximo = ahora.plusMonths(MESES_ANTICIPACION_MAXIMA);
        model.addAttribute("maxFechaHora", maximo.format(DATETIME_LOCAL_FORMAT));
        // Limites del <input type="date"> del selector de horarios. Si ya no
        // queda ningun turno libre hoy+24h (minimo despues de las 19:30), el
        // primer dia elegible es el siguiente.
        LocalDate minFecha = minimo.toLocalTime().isAfter(LocalTime.of(19, 30))
                ? minimo.toLocalDate().plusDays(1)
                : minimo.toLocalDate();
        model.addAttribute("minFecha", minFecha.toString());
        model.addAttribute("maxFecha", maximo.toLocalDate().toString());
    }

    private void validarPropietario(Cita cita, CustomUserDetails userDetails) {
        Long clienteId = userDetails.getUsuario().getId();
        if (!cita.getMascota().getCliente().getId().equals(clienteId)) {
            throw new AccessDeniedException("La cita no pertenece al cliente logueado");
        }
    }
}
