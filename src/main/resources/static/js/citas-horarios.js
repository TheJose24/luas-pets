/*
 * Selector de horarios para agendar y reprogramar citas.
 *
 * Marcado esperado:
 *   <div data-horarios data-url="/cliente/api/citas/disponibilidad"
 *        data-doctor="#doctorId"        (select del doctor) o data-doctor-id="3" (doctor fijo)
 *        data-fecha="#fechaCita"        (input type=date)
 *        data-destino="#fechaHora"      (input hidden que viaja en el POST, yyyy-MM-ddTHH:mm)
 *        data-excluir="12"              (opcional: cita que se esta reprogramando)
 *        data-preseleccion="2026-12-03T10:00"> (opcional: valor conservado tras un error)
 *     <div data-horarios-estado></div>
 *     <div data-horarios-grid></div>
 *   </div>
 *
 * Tambien maneja los chips de motivo rapido: [data-motivo-chips] con botones
 * [data-texto] que completan el textarea indicado en data-destino.
 */
(function () {
    'use strict';

    var MENSAJE_INICIAL = 'Elige un doctor y una fecha para ver los horarios libres.';
    var MENSAJE_SIN_FECHA = 'Elige una fecha para ver los horarios libres.';
    var MENSAJE_VACIO = 'No hay horarios libres este día — prueba otro día.';
    var MENSAJE_ERROR = 'No pudimos cargar los horarios. Revisa tu conexión e inténtalo de nuevo.';

    function iniciarSelector(raiz) {
        var url = raiz.getAttribute('data-url');
        var selectDoctor = raiz.getAttribute('data-doctor') ? document.querySelector(raiz.getAttribute('data-doctor')) : null;
        var doctorFijo = raiz.getAttribute('data-doctor-id');
        var inputFecha = document.querySelector(raiz.getAttribute('data-fecha'));
        var destino = document.querySelector(raiz.getAttribute('data-destino'));
        var excluir = raiz.getAttribute('data-excluir');
        var preseleccion = raiz.getAttribute('data-preseleccion') || '';
        var estado = raiz.querySelector('[data-horarios-estado]');
        var grid = raiz.querySelector('[data-horarios-grid]');
        var error = document.querySelector('[data-horarios-error]');
        var form = raiz.closest('form');
        var peticion = 0;

        if (!inputFecha || !destino || !estado || !grid) return;

        if (preseleccion.indexOf('T') > 0 && !inputFecha.value) {
            inputFecha.value = preseleccion.split('T')[0];
        }

        function doctorId() {
            return selectDoctor ? selectDoctor.value : doctorFijo;
        }

        function mostrarEstado(texto, tipo) {
            estado.textContent = texto;
            estado.className = 'lp-horarios-estado' + (tipo ? ' lp-horarios-estado-' + tipo : '');
            estado.hidden = !texto;
        }

        function ocultarError() {
            if (error) error.hidden = true;
            raiz.classList.remove('lp-horarios-invalido');
        }

        function seleccionar(boton) {
            grid.querySelectorAll('.lp-slot[aria-pressed="true"]').forEach(function (b) {
                b.setAttribute('aria-pressed', 'false');
            });
            boton.setAttribute('aria-pressed', 'true');
            destino.value = inputFecha.value + 'T' + boton.getAttribute('data-hora');
            ocultarError();
        }

        function crearGrupo(titulo, horarios) {
            if (horarios.length === 0) return null;
            var grupo = document.createElement('div');
            grupo.className = 'lp-slot-grupo';
            var cabecera = document.createElement('p');
            cabecera.className = 'lp-slot-grupo-titulo';
            cabecera.textContent = titulo;
            grupo.appendChild(cabecera);
            var lista = document.createElement('div');
            lista.className = 'lp-slot-lista';
            horarios.forEach(function (h) {
                var boton = document.createElement('button');
                boton.type = 'button';
                boton.className = 'lp-slot';
                boton.textContent = h.hora;
                boton.setAttribute('data-hora', h.hora);
                boton.setAttribute('aria-pressed', 'false');
                if (!h.disponible) {
                    boton.disabled = true;
                    boton.title = h.motivo || 'No disponible';
                    boton.setAttribute('aria-label', h.hora + ' — ' + (h.motivo || 'No disponible'));
                    if (h.motivo === 'Ocupado') boton.classList.add('lp-slot-ocupado');
                } else {
                    boton.title = 'Disponible';
                    boton.addEventListener('click', function () { seleccionar(boton); });
                }
                lista.appendChild(boton);
            });
            grupo.appendChild(lista);
            return grupo;
        }

        function pintar(horarios) {
            grid.innerHTML = '';
            var libres = horarios.filter(function (h) { return h.disponible; });
            if (libres.length === 0) {
                mostrarEstado(MENSAJE_VACIO, 'vacio');
            } else {
                mostrarEstado(libres.length + (libres.length === 1 ? ' horario libre' : ' horarios libres')
                    + ' · cada cita dura 30 minutos', 'info');
            }
            var manana = horarios.filter(function (h) { return h.hora < '12:00'; });
            var tarde = horarios.filter(function (h) { return h.hora >= '12:00'; });
            [crearGrupo('Mañana', manana), crearGrupo('Tarde', tarde)].forEach(function (g) {
                if (g) grid.appendChild(g);
            });

            // Restaura el horario conservado tras un error de validacion (solo
            // la primera carga y solo si sigue libre).
            if (preseleccion && preseleccion.split('T')[0] === inputFecha.value) {
                var hora = preseleccion.split('T')[1].substring(0, 5);
                var boton = grid.querySelector('.lp-slot[data-hora="' + hora + '"]:not([disabled])');
                if (boton) seleccionar(boton);
            }
            preseleccion = '';
        }

        function cargar() {
            destino.value = '';
            grid.innerHTML = '';
            var doctor = doctorId();
            var fecha = inputFecha.value;
            if (!doctor) {
                mostrarEstado(MENSAJE_INICIAL);
                return;
            }
            if (!fecha) {
                mostrarEstado(MENSAJE_SIN_FECHA);
                return;
            }
            if ((inputFecha.min && fecha < inputFecha.min) || (inputFecha.max && fecha > inputFecha.max)) {
                mostrarEstado('Elige una fecha entre el ' + formatear(inputFecha.min) + ' y el ' + formatear(inputFecha.max) + '.', 'vacio');
                return;
            }

            var actual = ++peticion;
            raiz.setAttribute('aria-busy', 'true');
            mostrarEstado('Buscando horarios libres…', 'cargando');

            var params = new URLSearchParams({ doctorId: doctor, fecha: fecha });
            if (excluir) params.append('excluirCitaId', excluir);

            fetch(url + '?' + params.toString(), { headers: { 'Accept': 'application/json' }, credentials: 'same-origin' })
                .then(function (respuesta) {
                    return respuesta.json().catch(function () { return null; }).then(function (datos) {
                        if (!respuesta.ok) {
                            throw new Error(datos && datos.error ? datos.error : MENSAJE_ERROR);
                        }
                        return datos;
                    });
                })
                .then(function (horarios) {
                    if (actual !== peticion) return;
                    pintar(Array.isArray(horarios) ? horarios : []);
                })
                .catch(function (e) {
                    if (actual !== peticion) return;
                    mostrarEstado(e && e.message ? e.message : MENSAJE_ERROR, 'vacio');
                })
                .finally(function () {
                    if (actual === peticion) raiz.removeAttribute('aria-busy');
                });
        }

        function formatear(iso) {
            if (!iso) return '';
            var p = iso.split('-');
            return p[2] + '/' + p[1] + '/' + p[0];
        }

        if (selectDoctor) selectDoctor.addEventListener('change', cargar);
        inputFecha.addEventListener('change', cargar);

        if (form) {
            form.addEventListener('submit', function (event) {
                if (!destino.value) {
                    event.preventDefault();
                    event.stopPropagation();
                    raiz.classList.add('lp-horarios-invalido');
                    if (error) error.hidden = false;
                    if (doctorId() && inputFecha.value) {
                        var primero = grid.querySelector('.lp-slot:not([disabled])');
                        if (primero) primero.focus();
                    }
                }
            });
        }

        cargar();
    }

    function iniciarMotivos(contenedor) {
        var textarea = document.querySelector(contenedor.getAttribute('data-destino'));
        if (!textarea) return;
        contenedor.querySelectorAll('[data-texto]').forEach(function (chip) {
            chip.addEventListener('click', function () {
                var texto = chip.getAttribute('data-texto');
                var actual = textarea.value.trim();
                if (actual.toLowerCase().indexOf(texto.toLowerCase()) !== -1) {
                    textarea.focus();
                    return;
                }
                var nuevo = actual ? actual.replace(/[.,;\s]+$/, '') + ', ' + texto.charAt(0).toLowerCase() + texto.slice(1) : texto;
                var max = parseInt(textarea.getAttribute('maxlength') || '255', 10);
                textarea.value = nuevo.substring(0, max);
                textarea.dispatchEvent(new Event('input', { bubbles: true }));
                textarea.focus();
            });
        });
    }

    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('[data-horarios]').forEach(iniciarSelector);
        document.querySelectorAll('[data-motivo-chips]').forEach(iniciarMotivos);
    });
})();
