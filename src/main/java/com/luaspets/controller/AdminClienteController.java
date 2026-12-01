package com.luaspets.controller;

import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.luaspets.exception.BusinessException;
import com.luaspets.model.Rol;
import com.luaspets.model.Usuario;
import com.luaspets.service.UsuarioService;

/**
 * Listado minimo de clientes para el personal: su unico proposito es poder
 * restablecer el acceso de quien olvido su contraseña (no hay envio de
 * correos). La contraseña temporal se muestra una sola vez como flash.
 */
@Controller
@RequestMapping("/admin/clientes")
public class AdminClienteController {

    private final UsuarioService usuarioService;

    public AdminClienteController(UsuarioService usuarioService) {
        this.usuarioService = usuarioService;
    }

    @GetMapping("")
    public String listar(Model model) {
        List<Usuario> clientes = usuarioService.listarPorRol(Rol.CLIENTE).stream()
                .sorted(Comparator.comparing(Usuario::getFechaRegistro,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        model.addAttribute("clientes", clientes);
        return "admin/clientes/lista";
    }

    @PostMapping("/{id}/restablecer-password")
    public String restablecerPassword(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        Usuario cliente = usuarioService.buscarPorId(id);
        try {
            String temporal = usuarioService.restablecerPassword(id, Rol.CLIENTE);
            redirectAttributes.addFlashAttribute("passwordTemporal", temporal);
            redirectAttributes.addFlashAttribute("passwordTemporalPara",
                    cliente.getNombre() + " " + cliente.getApellido() + " (" + cliente.getEmail() + ")");
        } catch (BusinessException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/clientes";
    }
}
