package com.nexum.service;

import com.nexum.controller.CheckoutSimuladoController;
import com.nexum.entity.*;
import com.nexum.exception.*;
import com.nexum.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.core.io.ClassPathResource;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PagoSimuladoService {
    private final AccesoService acceso;
    private final CursoRepository cursos;
    private final UsuarioRepository usuarios;
    private final PagoRepository pagos;
    private final InscripcionRepository inscripciones;
    private final ObjectProvider<JavaMailSender> correo;
    @Value("${app.mail.from:}")
    private String remitente;

    @Transactional
    public CheckoutSimuladoController.Resultado pagarCurso(CheckoutSimuladoController.Solicitud s) {
        if (acceso.esAdministrador()) throw new SolicitudInvalidaException("Las compras son para estudiantes");
        UUID usuarioId = acceso.obtenerIdUsuarioAutenticado();
        Usuario usuario = usuarios.findById(usuarioId).orElseThrow(() -> new RecursoNoEncontradoException("Usuario no encontrado"));
        Curso curso = cursos.findById(s.cursoId()).orElseThrow(() -> new RecursoNoEncontradoException("Curso no encontrado"));
        if (usuario.getDeletedAt()!=null || !Boolean.TRUE.equals(usuario.getEmailVerificado()))
            throw new SolicitudInvalidaException("Debes verificar tu correo antes de comprar");
        if (curso.getDeletedAt()!=null || curso.getEstado()!=EstadoCurso.PUBLICADO)
            throw new SolicitudInvalidaException("El curso no está disponible para comprar");
        if (curso.getPrecio()==null || curso.getPrecio().compareTo(BigDecimal.ZERO)<=0)
            throw new SolicitudInvalidaException("Este curso no requiere pago; utiliza la inscripción gratuita");
        if (inscripciones.existsByUsuario_IdAndCurso_Id(usuarioId, curso.getId()))
            throw new ConflictoException("Ya existe una inscripción a este curso");
        if ("TARJETA".equals(s.metodo())) {
            if (!Set.of("Visa","Mastercard","American Express").contains(s.marca()) ||
                s.ultimosCuatro()==null || !s.ultimosCuatro().matches("[0-9]{4}"))
                throw new SolicitudInvalidaException("Datos de tarjeta simulada no válidos");
        } else if ("YAPE".equals(s.metodo()) || "PLIN".equals(s.metodo())) {
            if (s.telefono()==null || !s.telefono().matches("9[0-9]{8}"))
                throw new SolicitudInvalidaException("Celular inválido");
        } else if ("TRANSFERENCIA".equals(s.metodo()) &&
                (s.banco()==null || !Set.of("BCP","BBVA","Interbank","Scotiabank","Otro banco").contains(s.banco())))
            throw new SolicitudInvalidaException("Banco inválido");
        String referencia = "SIM-" + UUID.randomUUID().toString().substring(0,12).toUpperCase();
        Pago pago = pagos.saveAndFlush(Pago.builder().usuario(usuario).curso(curso)
                .monto(curso.getPrecio()).moneda(curso.getMoneda()==null?"PEN":curso.getMoneda())
                .metodo(s.metodo()).estado("COMPLETADO").concepto("Compra simulada de curso")
                .referencia(referencia).build());
        inscripciones.saveAndFlush(Inscripcion.builder().usuario(usuario).curso(curso).pago(pago)
                .estado(Inscripcion.ESTADO_ACTIVA).progresoPorcentaje(BigDecimal.ZERO).build());
        // El correo se envía después del commit: nunca se informa una compra exitosa antes de persistir.
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
          new org.springframework.transaction.support.TransactionSynchronization() {
            @Override public void afterCommit() { enviarComprobante(usuario, curso, pago); }
          });
        return new CheckoutSimuladoController.Resultado(pago.getId(), referencia, "COMPLETADO", true, false);
    }
    private void enviarComprobante(Usuario usuario, Curso curso, Pago pago) {
        try {
            JavaMailSender sender = correo.getIfAvailable();
            if (sender == null) return;
            if (remitente == null || remitente.isBlank()) {
                org.slf4j.LoggerFactory.getLogger(PagoSimuladoService.class)
                    .warn("No se envió comprobante: configura app.mail.from");
                return;
            }
            var mensaje = sender.createMimeMessage();
            var helper = new MimeMessageHelper(mensaje, true, StandardCharsets.UTF_8.name());
            helper.setFrom(remitente, "NEXUM");
            helper.setTo(usuario.getEmail());
            helper.setSubject("NEXUM | Compra confirmada - " + pago.getReferencia());
            String html;
            try (var input = new ClassPathResource("mail/comprobante-pago.html").getInputStream()) {
                html = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
            html = html.replace("{{PREVIA}}", "Tu compra simulada fue confirmada y tu curso está disponible.")
                       .replace("{{DESCRIPCION}}", "Tu pago simulado se registró correctamente. Ya puedes acceder a tu nuevo curso en Mis aprendizajes.")
                       .replace("{{TIPO_PRODUCTO}}", "Curso")
                       .replace("{{DETALLES_EXTRA}}", "")
                       .replace("{{MENSAJE_FINAL}}", "Tu curso ya está disponible en Mis aprendizajes")
                       .replace("{{PRODUCTO}}", escaparHtml(curso.getTitulo()))
                       .replace("{{MONTO}}", escaparHtml(pago.getMoneda() + " " + pago.getMonto()))
                       .replace("{{METODO}}", escaparHtml(pago.getMetodo()))
                       .replace("{{REFERENCIA}}", escaparHtml(pago.getReferencia()));
            String texto = "NEXUM - Compra simulada confirmada\nCurso: " + curso.getTitulo()
                + "\nMonto: " + pago.getMoneda() + " " + pago.getMonto()
                + "\nMétodo: " + pago.getMetodo() + "\nReferencia: " + pago.getReferencia()
                + "\nTu curso está disponible en Mis aprendizajes."
                + "\nSimulación: no representa un cargo bancario real ni un comprobante tributario.";
            helper.setText(texto, html);
            sender.send(mensaje);
        } catch (Exception ex) {
            org.slf4j.LoggerFactory.getLogger(PagoSimuladoService.class)
                .warn("No se pudo enviar el comprobante simulado para pago {}", pago.getId(), ex);
        }
    }
    public void enviarComprobanteIa(String email, String monto, String metodo,
            String referencia, String tokens, String inicio, String fin) {
        try {
            JavaMailSender sender = correo.getIfAvailable();
            if (sender == null || remitente == null || remitente.isBlank()) {
                org.slf4j.LoggerFactory.getLogger(PagoSimuladoService.class)
                    .warn("Correo no configurado para comprobante IA {}", referencia);
                return;
            }
            var mensaje = sender.createMimeMessage();
            var helper = new MimeMessageHelper(mensaje, true, StandardCharsets.UTF_8.name());
            helper.setFrom(remitente, "NEXUM");
            helper.setTo(email);
            helper.setSubject("NEXUM | Suscripción IA confirmada - " + referencia);
            String html;
            try (var input = new ClassPathResource("mail/comprobante-pago.html").getInputStream()) {
                html = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
            html = html.replace("{{PREVIA}}", "Tu suscripción NEXUM AI está activa.")
                .replace("{{DESCRIPCION}}", "Tu pago simulado se registró correctamente. Ya puedes utilizar tu asistente académico NEXUM AI.")
                .replace("{{TIPO_PRODUCTO}}", "Suscripción")
                .replace("{{PRODUCTO}}", "NEXUM AI")
                .replace("{{MONTO}}", escaparHtml(monto))
                .replace("{{METODO}}", escaparHtml(metodo))
                .replace("{{REFERENCIA}}", escaparHtml(referencia))
                .replace("{{DETALLES_EXTRA}}", filaIa("Tokens asignados", tokens)
                    + filaIa("Activación", inicio) + filaIa("Vencimiento", fin)
                    + filaIa("Renovación", "Manual"))
                .replace("{{MENSAJE_FINAL}}", "Abre NEXUM AI para comenzar a aprender");
            String texto = "NEXUM - Suscripción IA confirmada\nPlan: NEXUM AI\nMonto: " + monto
                + "\nMétodo: " + metodo + "\nReferencia: " + referencia
                + "\nTokens asignados: " + tokens + "\nActivación: " + inicio
                + "\nVencimiento: " + fin + "\nRenovación: Manual"
                + "\nSimulación: no representa un cargo bancario real ni un comprobante tributario.";
            helper.setText(texto, html);
            sender.send(mensaje);
            org.slf4j.LoggerFactory.getLogger(PagoSimuladoService.class)
                .info("Comprobante IA enviado para referencia {}", referencia);
        } catch (Exception ex) {
            org.slf4j.LoggerFactory.getLogger(PagoSimuladoService.class)
                .warn("No se pudo enviar el comprobante IA {}", referencia, ex);
        }
    }
    private static String filaIa(String etiqueta, String valor) {
        return "<tr><td style=\"padding:4px 0;\">" + escaparHtml(etiqueta)
            + "</td><td style=\"text-align:right;color:#f8fafc;\">" + escaparHtml(valor) + "</td></tr>";
    }

    private static String escaparHtml(String valor) {
        if (valor == null) return "";
        return valor.replace("&", "&amp;").replace("<", "&lt;")
            .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

}
