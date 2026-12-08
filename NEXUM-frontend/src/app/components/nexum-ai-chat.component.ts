import { Component, DestroyRef, inject, signal, computed, ViewChild, ElementRef } from '@angular/core';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';
import { Marked, Tokens } from 'marked';
import hljs from 'highlight.js';
import katex from 'katex';
import DOMPurify from 'dompurify';
import { Router } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { DecimalPipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NexumAiService } from '../core/nexum-ai.service';
import { EstadoSuscripcionIaResponse, MensajeIa, ConversacionIaResponse } from '../core/nexum-ai.models';

@Component({
  selector: 'app-nexum-ai-chat',
  imports: [FormsModule, DecimalPipe],
  templateUrl: './nexum-ai-chat.component.html',
  styleUrl: './nexum-ai-chat.component.scss'
})
export class NexumAiChatComponent {
  private readonly router = inject(Router);
  readonly abriendoPlan = signal(false);
  readonly errorPlan = signal('');
  adquirirPlan(): void {
    if (this.abriendoPlan()) return;
    this.abriendoPlan.set(true); this.errorPlan.set('');
    this.api.obtenerPlanes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: async planes => {
        const plan = planes.find(p => p.nombre.trim().toUpperCase() === 'NEXUM AI');
        if (!plan) { this.errorPlan.set('El plan no está disponible en este momento.'); this.abriendoPlan.set(false); return; }
        try {
          if (await this.router.navigate(['/checkout'], { queryParams: { tipo: 'ia', id: plan.id } })) this.cerrar();
          else this.errorPlan.set('No se pudo abrir la pasarela de pagos.');
        } catch { this.errorPlan.set('No se pudo abrir la pasarela de pagos.'); }
        finally { this.abriendoPlan.set(false); }
      },
      error: e => { this.errorPlan.set(this.api.obtenerMensajeError(e)); this.abriendoPlan.set(false); }
    });
  }
  private readonly api = inject(NexumAiService);
  private readonly destroyRef = inject(DestroyRef);
  @ViewChild('feed') private feed?: ElementRef<HTMLElement>;
  readonly abierto = signal(false);
  readonly ampliado = signal(false);
  readonly cargando = signal(false);
  readonly enviando = signal(false);
  readonly estado = signal<EstadoSuscripcionIaResponse | null>(null);
  readonly mensajes = signal<MensajeIa[]>([]);
  readonly error = signal('');
  private readonly formatoTokens = new Intl.NumberFormat('es-PE', { maximumFractionDigits: 0 });
  readonly saldoTexto = computed(() => {
    const e = this.estado();
    return e ? `${this.formatoTokens.format(e.tokensDisponibles)} / ${this.formatoTokens.format(e.tokensAsignados)}` : '';
  });
  readonly porcentaje = computed(() => {
    const e = this.estado();
    return e?.tokensAsignados ? Math.max(0, Math.min(100, e.tokensDisponibles / e.tokensAsignados * 100)) : 0;
  });
  readonly historial = signal<ConversacionIaResponse[]>([]);
  readonly historialAbierto = signal(false);
  readonly cargandoHistorial = signal(false);
  readonly cargandoMensajes = signal(false);
  readonly gestionando = signal(false);
  readonly errorHistorial = signal('');
  readonly conversacionId = signal<string | null>(null);
  readonly menuId = signal<string | null>(null);
  readonly editarId = signal<string | null>(null);
  readonly eliminarId = signal<string | null>(null);
  tituloEdicion = '';
  private cursoId: string | null = null;
  private leccionId: string | null = null;
  readonly ocupado = computed(() => this.enviando() || this.cargandoMensajes() || this.gestionando());
  readonly grupos = computed(() => {
    const hoy = new Date(); const ayer = new Date(hoy); ayer.setDate(hoy.getDate()-1);
    const grupos: { etiqueta: string; items: ConversacionIaResponse[] }[] = [];
    for (const c of this.historial()) {
      const fecha = new Date(c.fechaCreacion);
      const etiqueta = fecha.toDateString() === hoy.toDateString() ? 'Hoy' : fecha.toDateString() === ayer.toDateString() ? 'Ayer' : 'Anteriores';
      let grupo = grupos.find(g => g.etiqueta === etiqueta);
      if (!grupo) { grupo = { etiqueta, items: [] }; grupos.push(grupo); }
      grupo.items.push(c);
    }
    return grupos;
  });
  pregunta = '';
  private readonly sanitizer = inject(DomSanitizer);
  readonly copiadoId = signal<string | null>(null);
  readonly errorCopia = signal('');
  private readonly markdown = this.crearMarkdown();
  readonly respuestasHtml = computed(() => {
    const resultado = new Map<string, SafeHtml>();
    for (const m of this.mensajes()) {
      if (m.rol !== 'asistente') continue;
      try {
        const html = this.markdown.parse(m.contenido, { async: false }) as string;
        // El HTML de Gemini nunca se considera confiable. Solo se permite
        // el subconjunto necesario de HTML y MathML después de sanitizar.
        const limpio = DOMPurify.sanitize(html, {
          USE_PROFILES: { html: true, mathMl: true },
          FORBID_TAGS: ['style', 'form', 'input', 'iframe', 'img', 'video', 'audio', 'object', 'embed', 'svg'],
          FORBID_ATTR: ['style', 'id', 'name', 'target'],
          ALLOW_DATA_ATTR: false
        });
        resultado.set(m.id, this.sanitizer.bypassSecurityTrustHtml(limpio));
      } catch {
        resultado.set(m.id, this.sanitizer.bypassSecurityTrustHtml(this.escapar(m.contenido)));
      }
    }
    return resultado;
  });

  private escapar(texto: string): string {
    return texto.replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c] ?? c));
  }

  private crearMarkdown(): Marked {
    const escapar = (s: string) => this.escapar(s);
    const formula = (s: string, displayMode: boolean) => {
      try { return katex.renderToString(s, { displayMode, output: 'mathml', trust: false, throwOnError: true, maxExpand: 100, maxSize: 10 }); }
      catch { return `<code>${escapar(s)}</code>`; }
    };
    return new Marked({ gfm: true, breaks: true }, {
      renderer: {
        html(token: Tokens.HTML | Tokens.Tag) { return escapar(token.text); },
        code(token: Tokens.Code) {
          const lang = (token.lang ?? '').trim().split(/\s+/)[0].toLowerCase();
          const conocido = !!lang && hljs.getLanguage(lang);
          const codigo = conocido ? hljs.highlight(token.text, { language: lang, ignoreIllegals: true }).value : escapar(token.text);
          return `<div class="ai-code"><div class="ai-code-head"><span>${escapar(lang || 'Código')}</span><button type="button" class="ai-copy-code">Copiar código</button></div><pre><code class="hljs">${codigo}</code></pre></div>`;
        }
      },
      extensions: [
        {
          name: 'nexumMathBlock', level: 'block',
          tokenizer(src: string) {
            const m = /^(?:\$\$([\s\S]+?)\$\$|\\\[([\s\S]+?)\\\])(?:[ \t]*\n|$)/.exec(src);
            if (m) return { type: 'nexumMathBlock', raw: m[0], text: m[1] ?? m[2] };
            return undefined;
          },
          renderer(token: Tokens.Generic) { return `<div class="ai-math-block">${formula(token['text'], true)}</div>`; }
        },
        {
          name: 'nexumMathInline', level: 'inline',
          start(src: string) { const i = src.search(/\$|\\\(/); return i < 0 ? undefined : i; },
          tokenizer(src: string) {
            const m = /^(?:\$\$([^\n]+?)\$\$|\\\[([^\n]+?)\\\]|\\\(([^\n]+?)\\\)|\$(?![\s\d$])([^\n$]+?)\$(?!\d))/.exec(src);
            if (m) return { type: 'nexumMathInline', raw: m[0], text: m[1] ?? m[2] ?? m[3] ?? m[4] };
            return undefined;
          },
          renderer(token: Tokens.Generic) { return formula(token['text'], false); }
        }
      ]
    });
  }

  async copiarRespuesta(m: MensajeIa): Promise<void> {
    this.errorCopia.set('');
    try { await navigator.clipboard.writeText(m.contenido); this.copiadoId.set(m.id); }
    catch { this.errorCopia.set('No se pudo copiar. Selecciona el texto manualmente.'); }
  }

  async copiarBloque(evento: MouseEvent): Promise<void> {
    const target = evento.target;
    if (!(target instanceof Element)) return;
    const boton = target.closest('button.ai-copy-code');
    if (!boton) return;
    const codigo = boton.closest('.ai-code')?.querySelector('pre code')?.textContent;
    if (codigo == null) return;
    this.errorCopia.set('');
    try { await navigator.clipboard.writeText(codigo); boton.textContent = 'Copiado'; }
    catch { this.errorCopia.set('No se pudo copiar el código.'); }
  }


  abrir(): void { this.abierto.set(true); if (!this.enviando()) this.actualizar(); this.cargarHistorial(); }
  cerrar(): void { this.abierto.set(false); this.ampliado.set(false); this.historialAbierto.set(false); }
  actualizar(): void {
    if (this.cargando() || this.enviando()) return;
    this.cargando.set(true); this.error.set('');
    this.api.consultarMiEstado().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: e => { this.estado.set({ ...e }); this.cargando.set(false); },
      error: e => { this.estado.set(null); this.error.set(this.api.obtenerMensajeError(e)); this.cargando.set(false); }
    });
  }
  nuevo(): void {
    if (this.ocupado()) return;
    this.conversacionId.set(null); this.cursoId = null; this.leccionId = null; this.historialAbierto.set(false); this.menuId.set(null); this.mensajes.set([]); this.pregunta = ''; this.error.set('');
  }
  enviar(): void {
    const texto = this.pregunta.trim();
    if (!texto || this.cargandoHistorial() || this.ocupado() || this.cargando() || !this.estado()?.puedeUsarIa) return;
    this.enviando.set(true); this.error.set(''); this.pregunta = '';
    this.agregar('usuario', texto);
    this.api.conversar(texto, this.conversacionId(), this.cursoId, this.leccionId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: r => {
        this.conversacionId.set(r.conversacionId);
        this.agregar('asistente', r.respuesta, r.tokensConsumidos);
        this.estado.update(e => {
          if (!e || !Number.isFinite(r.tokensDisponibles)) return e;
          const disponibles = Math.max(0, Math.min(e.tokensAsignados, r.tokensDisponibles));
          return {
            ...e,
            tokensDisponibles: disponibles,
            tokensConsumidos: e.tokensAsignados - disponibles,
            estado: disponibles === 0 && e.estado === 'ACTIVA' ? 'TOKENS_AGOTADOS' : e.estado,
            puedeUsarIa: e.puedeUsarIa && disponibles > 0
          };
        });
        this.enviando.set(false);
        this.actualizar(); this.cargarHistorial();
      },
      error: e => { this.enviando.set(false); this.pregunta = texto; this.mensajes.update(m => m.slice(0,-1)); const mensaje = this.api.obtenerMensajeError(e); this.actualizar(); this.error.set(mensaje); }
    });
  }
  cargarHistorial(): void {
    if (this.cargandoHistorial() || this.gestionando()) return;
    this.cargandoHistorial.set(true); this.errorHistorial.set('');
    this.api.listarConversaciones().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: lista => { this.historial.set(lista); this.cargandoHistorial.set(false); },
      error: e => { this.errorHistorial.set(this.api.obtenerMensajeError(e)); this.cargandoHistorial.set(false); }
    });
  }
  seleccionar(c: ConversacionIaResponse): void {
    if (this.ocupado()) return;
    this.cargandoMensajes.set(true); this.errorHistorial.set(''); this.error.set(''); this.menuId.set(null);
    this.api.obtenerMensajes(c.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: lista => {
        this.conversacionId.set(c.id);
        this.cursoId = lista[0]?.cursoId ?? null; this.leccionId = lista[0]?.leccionId ?? null;
        this.mensajes.set(lista.map(m => ({ id: m.id, rol: m.rol === 'USUARIO' ? 'usuario' : 'asistente', contenido: m.mensaje, fecha: m.fechaCreacion })));
        this.pregunta = ''; this.cargandoMensajes.set(false); this.historialAbierto.set(false); this.scroll();
      },
      error: e => { this.errorHistorial.set(this.api.obtenerMensajeError(e)); this.cargandoMensajes.set(false); }
    });
  }
  editar(c: ConversacionIaResponse): void { this.menuId.set(null); this.editarId.set(c.id); this.tituloEdicion = c.titulo; this.eliminarId.set(null); }
  confirmarRenombrado(): void {
    const id = this.editarId(); const titulo = this.tituloEdicion.trim();
    if (!id || !titulo || titulo.length > 150 || this.ocupado() || this.cargandoHistorial()) return;
    this.gestionando.set(true); this.errorHistorial.set('');
    this.api.renombrarConversacion(id, titulo).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.historial.update(cs => cs.map(c => c.id === id ? {...c, titulo} : c)); this.editarId.set(null); this.gestionando.set(false); this.cargarHistorial(); },
      error: e => { this.errorHistorial.set(this.api.obtenerMensajeError(e)); this.gestionando.set(false); }
    });
  }
  pedirEliminar(c: ConversacionIaResponse): void { this.menuId.set(null); this.editarId.set(null); this.eliminarId.set(c.id); }
  confirmarEliminar(): void {
    const id = this.eliminarId(); if (!id || this.ocupado() || this.cargandoHistorial()) return;
    this.gestionando.set(true); this.errorHistorial.set('');
    this.api.eliminarConversacion(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.historial.update(cs => cs.filter(c => c.id !== id)); this.eliminarId.set(null); this.gestionando.set(false); if (this.conversacionId() === id) this.nuevo(); this.cargarHistorial(); },
      error: e => { this.errorHistorial.set(this.api.obtenerMensajeError(e)); this.gestionando.set(false); }
    });
  }
  private scroll(): void { requestAnimationFrame(() => { const el = this.feed?.nativeElement; if (el) el.scrollTop = el.scrollHeight; }); }
  private agregar(rol: MensajeIa['rol'], contenido: string, tokensConsumidos?: number): void {
    this.mensajes.update(m => [...m, {id: crypto.randomUUID(), rol, contenido, fecha: new Date().toISOString(), tokensConsumidos}]);
    requestAnimationFrame(() => { const el = this.feed?.nativeElement; if (el) el.scrollTop = el.scrollHeight; });
  }
}
