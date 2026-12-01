/*
 * Subida de fotos (mascotas y productos).
 * - Clic o arrastrar y soltar sobre la vista previa; en el celular permite usar la cámara.
 * - Valida tipo (JPG/PNG/WebP) y reduce en el navegador las fotos grandes
 *   (máx. 1600 px, JPEG 85 %) para que suban rápido y no superen los 5 MB.
 */
(function () {
    'use strict';

    var TIPOS = ['image/jpeg', 'image/png', 'image/webp'];
    var LADO_MAXIMO = 1600;
    var PESO_SIN_REDUCIR = 1.5 * 1024 * 1024;

    function iniciar(zona) {
        var input = zona.querySelector('[data-photo-input]');
        var img = zona.querySelector('[data-photo-img]');
        var vacio = zona.querySelector('[data-photo-empty]');
        var quitar = zona.querySelector('[data-photo-clear]');
        var quitarCampo = zona.querySelector('[data-photo-remove]');
        var etiqueta = zona.querySelector('[data-photo-label]');
        var error = zona.querySelector('[data-photo-error]');
        var drop = zona.querySelector('[data-photo-drop]');
        var urlAnterior = null;

        function mostrarError(msg) {
            if (!error) return;
            error.textContent = msg || '';
            error.classList.toggle('d-none', !msg);
        }

        function mostrar(src) {
            if (urlAnterior) URL.revokeObjectURL(urlAnterior);
            urlAnterior = src && src.indexOf('blob:') === 0 ? src : null;
            img.src = src || '';
            img.classList.toggle('d-none', !src);
            vacio.classList.toggle('d-none', !!src);
            if (quitar) quitar.classList.toggle('d-none', !src);
            if (etiqueta) etiqueta.textContent = src ? 'Cambiar foto' : 'Subir foto';
        }

        function asignar(archivo) {
            var dt = new DataTransfer();
            dt.items.add(archivo);
            input.files = dt.files;
        }

        function reducir(archivo) {
            return new Promise(function (resolve) {
                var url = URL.createObjectURL(archivo);
                var imagen = new Image();
                imagen.onload = function () {
                    var escala = Math.min(1, LADO_MAXIMO / Math.max(imagen.width, imagen.height));
                    if (escala === 1 && archivo.size <= PESO_SIN_REDUCIR) {
                        URL.revokeObjectURL(url);
                        resolve(archivo);
                        return;
                    }
                    var canvas = document.createElement('canvas');
                    canvas.width = Math.round(imagen.width * escala);
                    canvas.height = Math.round(imagen.height * escala);
                    canvas.getContext('2d').drawImage(imagen, 0, 0, canvas.width, canvas.height);
                    URL.revokeObjectURL(url);
                    canvas.toBlob(function (blob) {
                        resolve(blob ? new File([blob], 'foto.jpg', { type: 'image/jpeg' }) : archivo);
                    }, 'image/jpeg', 0.85);
                };
                imagen.onerror = function () {
                    URL.revokeObjectURL(url);
                    resolve(null);
                };
                imagen.src = url;
            });
        }

        function procesar(archivo) {
            mostrarError('');
            if (!archivo) return;
            if (TIPOS.indexOf(archivo.type) === -1) {
                input.value = '';
                mostrarError('Ese archivo no es una foto compatible. Usa JPG, PNG o WebP.');
                return;
            }
            reducir(archivo).then(function (final) {
                if (!final) {
                    input.value = '';
                    mostrarError('No pudimos abrir esa imagen. Prueba con otra foto.');
                    return;
                }
                if (final.size > 5 * 1024 * 1024) {
                    input.value = '';
                    mostrarError('La foto pesa más de 5 MB. Elige una más liviana.');
                    return;
                }
                if (final !== archivo) asignar(final);
                if (quitarCampo) quitarCampo.value = 'false';
                mostrar(URL.createObjectURL(final));
            });
        }

        input.addEventListener('change', function () {
            procesar(input.files && input.files[0]);
        });

        if (quitar) {
            quitar.addEventListener('click', function () {
                input.value = '';
                if (quitarCampo) quitarCampo.value = 'true';
                mostrarError('');
                mostrar(null);
            });
        }

        if (drop) {
            ['dragenter', 'dragover'].forEach(function (ev) {
                drop.addEventListener(ev, function (e) {
                    e.preventDefault();
                    drop.classList.add('is-dragover');
                });
            });
            ['dragleave', 'drop'].forEach(function (ev) {
                drop.addEventListener(ev, function (e) {
                    e.preventDefault();
                    drop.classList.remove('is-dragover');
                });
            });
            drop.addEventListener('drop', function (e) {
                var archivo = e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files[0];
                if (archivo) {
                    asignar(archivo);
                    procesar(archivo);
                }
            });
        }
    }

    document.querySelectorAll('[data-photo-upload]').forEach(iniciar);
})();
