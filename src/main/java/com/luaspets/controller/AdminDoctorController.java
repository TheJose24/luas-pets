package com.luaspets.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.luaspets.exception.BusinessException;
import com.luaspets.exception.ResourceNotFoundException;
import com.luaspets.model.Rol;
import com.luaspets.model.Usuario;
import com.luaspets.service.UsuarioService;

@Controller
@RequestMapping("/admin/doctores")
public class AdminDoctorController {

    private final UsuarioService usuarioService;

    public AdminDoctorController(UsuarioService usuarioService) {
        this.usuarioService = usuarioService;
    }

    @GetMapping("")
    public String listar(Model model) {
        model.addAttribute("doctores", usuarioService.listarPorRol(Rol.DOCTOR));
        return "admin/doctores/lista";
    }

    @GetMapping("/nuevo")
    public String nuevoForm(Model model) {
        model.addAttribute("doctor", new Usuario());
        return "admin/doctores/formulario";
    }

    @PostMapping("/nuevo")
    public String nuevo(@ModelAttribute Usuario doctor, RedirectAttributes redirectAttributes) {
        try {
            usuarioService.crearDoctor(doctor);
        } catch (BusinessException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/doctores/nuevo";
        }
        return "redirect:/admin/doctores?exito";
    }

    @GetMapping("/{id}/editar")
    public String editarForm(@PathVariable Long id, Model model) {
        Usuario doctor = usuarioService.buscarPorId(id);
        if (doctor.getRol() != Rol.DOCTOR) {
            throw new ResourceNotFoundException("Doctor no encontrado con id: " + id);
        }
        // Copia solo con los datos editables: nunca se envia el hash de la
        // contraseña a la vista ni se modifica la entidad gestionada.
        Usuario formulario = new Usuario();
        formulario.setId(doctor.getId());
        formulario.setNombre(doctor.getNombre());
        formulario.setApellido(doctor.getApellido());
        formulario.setEmail(doctor.getEmail());
        formulario.setTelefono(doctor.getTelefono());
        model.addAttribute("doctor", formulario);
        model.addAttribute("modoEdicion", true);
        return "admin/doctores/formulario";
    }

    @PostMapping("/{id}/editar")
    public String editar(@PathVariable Long id, @RequestParam String nombre, @RequestParam String apellido,
            @RequestParam(required = false) String telefono, @RequestParam(required = false) String password,
            RedirectAttributes redirectAttributes) {
        try {
            usuarioService.actualizarDoctor(id, nombre, apellido, telefono, password);
        } catch (BusinessException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/doctores/" + id + "/editar";
        }
        redirectAttributes.addFlashAttribute("exito", "Datos del doctor actualizados correctamente.");
        return "redirect:/admin/doctores";
    }

    @PostMapping("/{id}/restablecer-password")
    public String restablecerPassword(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        Usuario doctor = usuarioService.buscarPorId(id);
        try {
            String temporal = usuarioService.restablecerPassword(id, Rol.DOCTOR);
            redirectAttributes.addFlashAttribute("passwordTemporal", temporal);
            redirectAttributes.addFlashAttribute("passwordTemporalPara",
                    doctor.getNombre() + " " + doctor.getApellido() + " (" + doctor.getEmail() + ")");
        } catch (BusinessException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/doctores";
    }

    @PostMapping("/{id}/desactivar")
    public String desactivar(@PathVariable Long id) {
        usuarioService.desactivarUsuario(id);
        return "redirect:/admin/doctores";
    }

    @PostMapping("/{id}/activar")
    public String activar(@PathVariable Long id) {
        usuarioService.activarUsuario(id);
        return "redirect:/admin/doctores";
    }
}
