package com.luaspets.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.luaspets.exception.BusinessException;
import com.luaspets.exception.ResourceNotFoundException;
import com.luaspets.model.EstadoMascota;
import com.luaspets.model.Mascota;
import com.luaspets.model.Usuario;
import com.luaspets.repository.MascotaRepository;
import com.luaspets.repository.UsuarioRepository;

@Service
public class MascotaService {

    private final MascotaRepository mascotaRepository;
    private final UsuarioRepository usuarioRepository;

    public MascotaService(MascotaRepository mascotaRepository, UsuarioRepository usuarioRepository) {
        this.mascotaRepository = mascotaRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional
    public Mascota registrarMascota(Mascota mascota, Long clienteId) {
        Usuario cliente = usuarioRepository.findById(clienteId)
                .orElseThrow(() -> new ResourceNotFoundException("Cliente no encontrado con id: " + clienteId));
        if (mascota.getFechaNacimiento() != null && mascota.getFechaNacimiento().isAfter(LocalDate.now())) {
            throw new BusinessException("La fecha de nacimiento no puede ser futura");
        }
        mascota.setId(null);
        mascota.setCliente(cliente);
        if (mascota.getEstado() == null) {
            mascota.setEstado(EstadoMascota.ACTIVO);
        }
        return mascotaRepository.save(mascota);
    }

    /** Mascotas del cliente sin las dadas de baja. */
    public List<Mascota> listarPorCliente(Long clienteId) {
        return mascotaRepository.findByClienteIdAndEstadoNotOrderById(clienteId, EstadoMascota.INACTIVO);
    }

    /**
     * Actualiza los datos editables de una mascota del cliente. La foto solo
     * cambia si se envía una nueva ({@code nuevaFotoUrl}) o se pide quitarla.
     * @return la URL de la foto anterior si dejó de usarse (para borrarla del disco), o null.
     */
    @Transactional
    public String actualizarMascota(Long id, Long clienteId, Mascota datos, String nuevaFotoUrl, boolean quitarFoto) {
        Mascota mascota = buscarDelCliente(id, clienteId);
        if (datos.getFechaNacimiento() != null && datos.getFechaNacimiento().isAfter(LocalDate.now())) {
            throw new BusinessException("La fecha de nacimiento no puede ser futura");
        }
        mascota.setNombre(datos.getNombre());
        mascota.setEspecie(datos.getEspecie());
        mascota.setRaza(datos.getRaza());
        mascota.setSexo(datos.getSexo());
        mascota.setFechaNacimiento(datos.getFechaNacimiento());
        mascota.setPeso(datos.getPeso());
        mascota.setAlergias(datos.getAlergias());
        String anterior = mascota.getFotoUrl();
        if (nuevaFotoUrl != null) {
            mascota.setFotoUrl(nuevaFotoUrl);
        } else if (quitarFoto) {
            mascota.setFotoUrl(null);
        } else {
            anterior = null;
        }
        mascotaRepository.save(mascota);
        return anterior;
    }

    /** Baja lógica: la mascota deja de mostrarse y no admite citas, pero conserva su historial. */
    @Transactional
    public void darDeBaja(Long id, Long clienteId) {
        Mascota mascota = buscarDelCliente(id, clienteId);
        mascota.setEstado(EstadoMascota.INACTIVO);
        mascotaRepository.save(mascota);
    }

    private Mascota buscarDelCliente(Long id, Long clienteId) {
        Mascota mascota = buscarPorIdConCliente(id);
        if (!mascota.getCliente().getId().equals(clienteId)) {
            throw new ResourceNotFoundException("Mascota no encontrada con id: " + id);
        }
        return mascota;
    }

    public Mascota buscarPorId(Long id) {
        return mascotaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Mascota no encontrada con id: " + id));
    }

    public Mascota buscarPorIdConCliente(Long id) {
        return mascotaRepository.findWithClienteById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Mascota no encontrada con id: " + id));
    }
}
