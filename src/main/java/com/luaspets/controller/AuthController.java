package com.luaspets.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.luaspets.exception.BusinessException;
import com.luaspets.model.Usuario;
import com.luaspets.security.CustomUserDetails;
import com.luaspets.service.UsuarioService;

@Controller
public class AuthController {

    private final UsuarioService usuarioService;

    public AuthController(UsuarioService usuarioService) {
        this.usuarioService = usuarioService;
    }

    @InitBinder("usuario")
    public void registrationFields(WebDataBinder binder) {
        binder.setAllowedFields("nombre", "apellido", "email", "password", "telefono");
    }

    @GetMapping("/")
    public String index(@AuthenticationPrincipal CustomUserDetails userDetails) {
        if (userDetails != null) {
            return switch (userDetails.getUsuario().getRol()) {
                case ADMIN -> "redirect:/admin/dashboard";
                case DOCTOR -> "redirect:/doctor/dashboard";
                case CLIENTE -> "redirect:/cliente/dashboard";
            };
        }
        return "index";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    // Recuperacion asistida: la app no envia correos, asi que se explica como
    // pedir al personal que restablezca el acceso (ver AdminClienteController).
    @GetMapping("/recuperar")
    public String recuperar() {
        return "recuperar";
    }

    @GetMapping("/registro")
    public String registroForm(Model model) {
        model.addAttribute("usuario", new Usuario());
        return "registro";
    }

    @PostMapping("/registro")
    public String registrar(@ModelAttribute Usuario usuario,
            @RequestParam(required = false) String confirmPassword, Model model,
            RedirectAttributes redirectAttributes) {
        if (usuario.getPassword() == null || usuario.getPassword().length() < 8) {
            model.addAttribute("error", "La contraseña debe tener al menos 8 caracteres");
            return "registro";
        }
        if (confirmPassword == null || confirmPassword.isEmpty() || !confirmPassword.equals(usuario.getPassword())) {
            model.addAttribute("error", "Las contraseñas no coinciden");
            return "registro";
        }
        try {
            usuarioService.registrarCliente(usuario);
        } catch (BusinessException e) {
            model.addAttribute("error", e.getMessage());
            return "registro";
        }
        // Prellena el correo en el login para que el usuario solo escriba su contraseña.
        redirectAttributes.addFlashAttribute("emailRegistrado", usuario.getEmail());
        return "redirect:/login?registrado";
    }
}
