package com.luaspets.controller;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Si una foto supera el límite HTTP de subida, en lugar de la página de error
 * devuelve al usuario al mismo formulario con un mensaje claro.
 */
@ControllerAdvice
public class UploadExceptionAdvice {

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public String imagenDemasiadoGrande(HttpServletRequest request, RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("error", "La imagen es demasiado grande. Elige una foto de hasta 5 MB.");
        // Vuelve a la misma ruta de la petición (nunca a un Referer externo).
        return "redirect:" + request.getRequestURI().substring(request.getContextPath().length());
    }
}
