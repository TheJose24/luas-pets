package com.luaspets.controller;

import java.time.LocalDate;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.luaspets.exception.BusinessException;
import com.luaspets.repository.CitaRepository;
import com.luaspets.security.CustomUserDetails;
import com.luaspets.service.CitaService;

/**
 * API JSON del selector de horarios de agendar/reprogramar cita. Solo
 * informa disponibilidad: la validacion definitiva sigue ocurriendo en
 * CitaService al enviar el formulario.
 */
@RestController
@RequestMapping("/cliente/api/citas")
public class CitaApiController {

    private final CitaService citaService;
    private final CitaRepository citaRepository;

    public CitaApiController(CitaService citaService, CitaRepository citaRepository) {
        this.citaService = citaService;
        this.citaRepository = citaRepository;
    }

    @GetMapping("/disponibilidad")
    public ResponseEntity<?> disponibilidad(@RequestParam Long doctorId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @RequestParam(required = false) Long excluirCitaId,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        // Solo se excluye una cita propia del cliente: con una ajena se
        // ignora el parametro y su horario sigue contando como ocupado.
        Long clienteId = userDetails.getUsuario().getId();
        Long excluir = excluirCitaId == null ? null
                : citaRepository.findById(excluirCitaId)
                        .filter(c -> c.getMascota().getCliente().getId().equals(clienteId))
                        .map(c -> c.getId())
                        .orElse(null);
        try {
            return ResponseEntity.ok(citaService.consultarDisponibilidad(doctorId, fecha, excluir));
        } catch (BusinessException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
