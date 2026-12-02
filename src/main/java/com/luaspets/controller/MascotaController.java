package com.luaspets.controller;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import com.luaspets.dto.ConsultaExpediente;
import com.luaspets.dto.ExpedienteMascota;
import com.luaspets.exception.BusinessException;
import com.luaspets.model.Cita;
import com.luaspets.model.HistorialMedico;
import com.luaspets.model.Mascota;
import com.luaspets.security.CustomUserDetails;
import com.luaspets.service.CitaService;
import com.luaspets.service.ImagenStorageService;
import com.luaspets.service.ExpedientePdfService;
import com.luaspets.service.ExpedienteService;
import com.luaspets.service.HistorialMedicoService;
import com.luaspets.service.MascotaService;

@Controller
@RequestMapping("/cliente/mascotas")
public class MascotaController {

    private final MascotaService mascotaService;
    private final CitaService citaService;
    private final HistorialMedicoService historialMedicoService;
    private final ExpedienteService expedienteService;
    private final ExpedientePdfService expedientePdfService;
    private final ImagenStorageService imagenStorageService;

    public MascotaController(MascotaService mascotaService, CitaService citaService,
            HistorialMedicoService historialMedicoService, ExpedienteService expedienteService,
            ExpedientePdfService expedientePdfService, ImagenStorageService imagenStorageService) {
        this.imagenStorageService = imagenStorageService;
        this.mascotaService = mascotaService;
        this.citaService = citaService;
        this.historialMedicoService = historialMedicoService;
        this.expedienteService = expedienteService;
        this.expedientePdfService = expedientePdfService;
    }

    @GetMapping("")
    public String listar(@AuthenticationPrincipal CustomUserDetails userDetails, Model model) {
        Long clienteId = userDetails.getUsuario().getId();
        model.addAttribute("mascotas", mascotaService.listarPorCliente(clienteId));
        return "cliente/mascotas/lista";
    }

    @GetMapping("/nueva")
    public String nuevaForm(Model model) {
        model.addAttribute("mascota", new Mascota());
        model.addAttribute("esEdicion", false);
        return "cliente/mascotas/formulario";
    }

    // Lista blanca de los campos que envia el formulario: impide que un POST
    // fabricado fije id (sobrescribiendo la mascota de otro cliente), cliente
    // o estado.
    @InitBinder("mascota")
    public void camposMascota(WebDataBinder binder) {
        // La foto llega como archivo aparte ("foto"); fotoUrl nunca se acepta del formulario.
        binder.setAllowedFields("nombre", "especie", "raza", "sexo", "fechaNacimiento", "peso", "alergias");
    }

    @PostMapping("/nueva")
    public String nueva(@ModelAttribute Mascota mascota,
            @RequestParam(value = "foto", required = false) MultipartFile foto,
            @AuthenticationPrincipal CustomUserDetails userDetails, Model model) {
        Long clienteId = userDetails.getUsuario().getId();
        String fotoGuardada = null;
        Mascota creada;
        try {
            fotoGuardada = imagenStorageService.guardar(foto, "mascotas");
            mascota.setFotoUrl(fotoGuardada);
            creada = mascotaService.registrarMascota(mascota, clienteId);
        } catch (BusinessException e) {
            imagenStorageService.eliminar(fotoGuardada);
            mascota.setFotoUrl(null);
            model.addAttribute("error", e.getMessage());
            model.addAttribute("esEdicion", false);
            return "cliente/mascotas/formulario";
        }
        // Lleva al perfil recién creado, con el siguiente paso sugerido (agendar).
        return "redirect:/cliente/mascotas/" + creada.getId() + "?nueva";
    }

    @GetMapping("/{id:[0-9]+}/editar")
    public String editarForm(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails userDetails,
            Model model) {
        model.addAttribute("mascota", buscarMascotaDelClienteLogueado(id, userDetails));
        model.addAttribute("esEdicion", true);
        return "cliente/mascotas/formulario";
    }

    @PostMapping("/{id:[0-9]+}/editar")
    public String editar(@PathVariable Long id, @ModelAttribute Mascota mascota,
            @RequestParam(value = "foto", required = false) MultipartFile foto,
            @RequestParam(value = "quitarFoto", defaultValue = "false") boolean quitarFoto,
            @AuthenticationPrincipal CustomUserDetails userDetails, Model model) {
        Long clienteId = userDetails.getUsuario().getId();
        String fotoGuardada = null;
        try {
            fotoGuardada = imagenStorageService.guardar(foto, "mascotas");
            String anterior = mascotaService.actualizarMascota(id, clienteId, mascota, fotoGuardada, quitarFoto);
            imagenStorageService.eliminar(anterior);
        } catch (BusinessException e) {
            imagenStorageService.eliminar(fotoGuardada);
            Mascota actual = buscarMascotaDelClienteLogueado(id, userDetails);
            mascota.setId(id);
            mascota.setFotoUrl(actual.getFotoUrl());
            model.addAttribute("mascota", mascota);
            model.addAttribute("error", e.getMessage());
            model.addAttribute("esEdicion", true);
            return "cliente/mascotas/formulario";
        }
        return "redirect:/cliente/mascotas/" + id + "?actualizada";
    }

    @PostMapping("/{id:[0-9]+}/baja")
    public String darDeBaja(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails userDetails) {
        mascotaService.darDeBaja(id, userDetails.getUsuario().getId());
        return "redirect:/cliente/mascotas?baja";
    }

    @GetMapping("/{id:[0-9]+}")
    public String perfil(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails userDetails,
            Model model) {
        Mascota mascota = buscarMascotaDelClienteLogueado(id, userDetails);

        List<Cita> citas = citaService.listarPorMascota(id);
        List<HistorialMedico> historiales = historialMedicoService.listarPorMascota(id);

        model.addAttribute("expediente", expedienteService.construir(mascota, citas, historiales));
        model.addAttribute("consultas", expedienteService.construirConsultas(historiales));
        model.addAttribute("citas", citas);
        return "cliente/mascotas/perfil";
    }

    @GetMapping("/{id:[0-9]+}/expediente.pdf")
    public ResponseEntity<byte[]> expedientePdf(@PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        Mascota mascota = buscarMascotaDelClienteLogueado(id, userDetails);

        List<Cita> citas = citaService.listarPorMascota(id);
        List<HistorialMedico> historiales = historialMedicoService.listarPorMascota(id);
        ExpedienteMascota expediente = expedienteService.construir(mascota, citas, historiales);
        List<ConsultaExpediente> consultas = expedienteService.construirConsultas(historiales);

        // El propio cliente ya conoce sus datos de contacto: se omiten para no
        // ser redundantes (a diferencia de la version que descarga el doctor).
        byte[] pdf = expedientePdfService.generar(expediente, consultas, false);

        return construirRespuestaPdf(pdf, expediente);
    }

    // Misma validacion de propiedad que usa el endpoint de vista, extraida
    // aqui para que el endpoint de descarga del PDF nunca pueda tener permisos
    // distintos (y por lo tanto mas laxos) que la vista equivalente.
    private Mascota buscarMascotaDelClienteLogueado(Long id, CustomUserDetails userDetails) {
        Long clienteId = userDetails.getUsuario().getId();
        Mascota mascota = mascotaService.buscarPorIdConCliente(id);
        if (!mascota.getCliente().getId().equals(clienteId)) {
            throw new AccessDeniedException("La mascota no pertenece al cliente logueado");
        }
        return mascota;
    }

    private ResponseEntity<byte[]> construirRespuestaPdf(byte[] pdf, ExpedienteMascota expediente) {
        String codigoSinSimbolo = expediente.getCodigo() == null ? ""
                : expediente.getCodigo().replace("#", "");
        String nombreArchivo = "expediente-" + sanear(expediente.getNombre()) + "-" + codigoSinSimbolo + ".pdf";

        ContentDisposition disposition = ContentDisposition.attachment().filename(nombreArchivo).build();

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentLength(pdf.length)
                .body(pdf);
    }

    private String sanear(String texto) {
        if (texto == null) {
            return "";
        }
        String sinAcentos = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sinAcentos.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
    }
}
