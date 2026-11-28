package com.luaspets.service;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.luaspets.exception.BusinessException;
import com.luaspets.exception.ResourceNotFoundException;
import com.luaspets.model.Producto;
import com.luaspets.repository.ProductoRepository;

@Service
public class ProductoService {

    private final ProductoRepository productoRepository;

    public ProductoService(ProductoRepository productoRepository) {
        this.productoRepository = productoRepository;
    }

    public List<Producto> listarActivos() {
        return productoRepository.findByActivoTrue();
    }

    public List<String> listarCategoriasActivas() {
        return productoRepository.findCategoriasActivas();
    }

    public Producto buscarPorId(Long id) {
        return productoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Producto no encontrado con id: " + id));
    }

    @Transactional
    public Producto crearProducto(Producto producto) {
        validarDatos(producto);
        producto.setId(null);
        producto.setActivo(true);
        return productoRepository.save(producto);
    }

    public List<Producto> buscarPorCategoria(String categoria) {
        return productoRepository.findByCategoriaAndActivoTrue(categoria);
    }

    public List<Producto> buscarPorNombre(String nombre) {
        return productoRepository.findByNombreContainingIgnoreCaseAndActivoTrue(nombre);
    }

    @Transactional
    public Producto actualizarProducto(Long id, Producto datos) {
        Producto producto = buscarPorId(id);
        validarDatos(datos);
        producto.setNombre(datos.getNombre());
        producto.setDescripcion(datos.getDescripcion());
        producto.setPrecio(datos.getPrecio());
        producto.setStock(datos.getStock());
        producto.setCategoria(datos.getCategoria());
        producto.setImagenUrl(datos.getImagenUrl());
        return productoRepository.save(producto);
    }

    @Transactional
    public void desactivarProducto(Long id) {
        Producto producto = buscarPorId(id);
        producto.setActivo(false);
        productoRepository.save(producto);
    }

    @Transactional
    public void activarProducto(Long id) {
        Producto producto = buscarPorId(id);
        producto.setActivo(true);
        productoRepository.save(producto);
    }

    private void validarDatos(Producto datos) {
        if (datos.getNombre() == null || datos.getNombre().isBlank()) {
            throw new BusinessException("El nombre del producto es obligatorio");
        }
        if (datos.getPrecio() == null || datos.getPrecio().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("El precio debe ser mayor a 0");
        }
        if (datos.getStock() == null || datos.getStock() < 0) {
            throw new BusinessException("El stock no puede ser negativo");
        }
    }
}
