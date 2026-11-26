import java.awt.*;
import java.awt.event.*;
import java.awt.font.TextAttribute;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.prefs.Preferences;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.ComboPopup;
import javax.swing.text.*;

/**
 * NetUni - app desktop (Java Swing) com a mesma cara e as mesmas funcoes da versao web no celular
 * (web/index.html): tema "planeta Netuno", barra de navegacao embaixo e a mesma API REST.
 *
 * Como rodar (Java 17 ou mais novo, sem bibliotecas extras):
 *   java NetUniApp.java
 *   java NetUniApp.java --api=http://localhost:8080      (usa a API local)
 *
 * Telas e requisitos:
 *   Landing / Entrar / Criar conta ..... RF01, RF02
 *   Anuncios (busca, detalhe, publicar)  RF04, RF05, RF06, RF07
 *   Comunidades (filtro por etiqueta) .. RF13
 *   Chat ............................... RF08
 *   Contratacoes (status, pagamento) ... RF09, RF10, RF11
 *   Perfil (portfolio, avaliacoes) ..... RF03, RF11, RF12
 */
public class NetUniApp extends JLayeredPane {

    // ================================================================ tema (mesmas cores do CSS da web)
    static final Color ESPACO = hex("#040a24"), ESPACO2 = hex("#0a1640");
    static final Color PAINEL = new Color(16, 34, 96, 140), PAINEL_FORTE = hex("#0c1a4d"), JANELA_TOPO = hex("#0f1f5a");
    static final Color LINHA = new Color(130, 175, 255, 51), LINHA_FRACA = new Color(130, 175, 255, 20);
    static final Color TEXTO = hex("#e8efff"), CINZA = hex("#9fb2d9");
    static final Color AZUL = hex("#2f6bff"), AZUL_ESCURO = hex("#1e4bd8"), CIANO = hex("#19b8ff"), ANEL = hex("#2ee6a0");
    static final Color ROSA = hex("#ff4d7d"), VERDE = hex("#34e8a4"), ERRO = hex("#ff8a8a"), AMARELO = hex("#ffd166");
    static final Color VERDE_CLARO = new Color(46, 230, 160, 36), AZUL_CLARO = new Color(25, 184, 255, 36);
    static final Color CAMPO = new Color(4, 10, 36, 180), TEXTO_ESCURO = hex("#04122e");

    static final String FAMILIA, FAMILIA_TITULO;
    static {
        Set<String> fs = new HashSet<>(Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        FAMILIA = fs.contains("Exo 2") ? "Exo 2" : fs.contains("Avenir Next") ? "Avenir Next" : fs.contains("Segoe UI") ? "Segoe UI" : "SansSerif";
        FAMILIA_TITULO = fs.contains("Orbitron") ? "Orbitron" : FAMILIA;
    }
    static Font F(int estilo, float tam) { return new Font(FAMILIA, estilo, 12).deriveFont(estilo, tam); }
    static Font FT(float tam) { return new Font(FAMILIA_TITULO, Font.BOLD, 12).deriveFont(Font.BOLD, tam); }
    static Color hex(String h) { return Color.decode(h); }
    static Color alfa(Color c, int a) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), a); }
    static Color corOu(String h, Color padrao) { try { return h == null ? padrao : Color.decode(h.trim()); } catch (Exception e) { return padrao; } }

    static final BufferedImage LOGO = carregarLogo();
    static BufferedImage carregarLogo() {
        for (String p : new String[]{"logo.png", "../web/logo.png", "web/logo.png", "../../web/logo.png"}) {
            try { File f = new File(p); if (f.isFile()) return ImageIO.read(f); } catch (Exception ignorado) { }
        }
        return null;
    }

    // ================================================================ estado
    static final String API_PADRAO = "https://netuni-api.onrender.com";
    static String apiArg;
    final Preferences prefs = Boolean.getBoolean("netuni.semPrefs") ? null : Preferences.userRoot().node("br/una/netuni");
    String api, token;
    Map<String, Object> usuario;
    String tela, tipo = "", busca = "";
    List<Object> comunidades = new ArrayList<>();
    Map<String, Object> comunidadeAberta;   // comunidade escolhida na aba Comunidades (filtro)
    Long conversaAberta;
    Timer timerChat;
    volatile boolean apiOnline;
    int geracao, geracaoModal, seqServicos;
    String assinaturaMsgs = "";

    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(90)).build();
    final ExecutorService pool = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "netuni-api"); t.setDaemon(true); return t; });

    // componentes fixos
    final JPanel base, telas, app, areaConteudo;
    final CardLayout cartoes = new CardLayout();
    final JScrollPane landingScroll, authScroll;
    final Btn btnEntrar, btnSair;
    final JPanel nav;
    final Map<String, ItemNav> itensNav = new LinkedHashMap<>();
    final Modal modal = new Modal();
    final Toast toast = new Toast();
    Planeta planeta;
    String visivel = "landing";

    // autenticacao
    Abas abasAuth;
    Coluna formLogin, formCadastro;
    Campo lEmail, cNome, cEmail, cCurso, cSemestre;
    Senha lSenha, cSenha;
    Texto erroLogin, erroCadastro;
    Btn btnLogin, btnCadastro;
    Texto statusApi;
    JLabel apiAtual;

    // telas que se atualizam sozinhas
    Coluna listaServicos, listaConversas, mensagens;
    JScrollPane spMensagens;
    JPanel chatLayout, painelConversa;

    NetUniApp() {
        api = apiArg != null ? apiArg : Optional.ofNullable(ler("netuni_api")).orElse(API_PADRAO);
        if (apiArg != null) gravar("netuni_api", apiArg);
        token = ler("netuni_token");

        base = new Ceu();
        base.setLayout(new BorderLayout());
        btnEntrar = new Btn("Entrar", Btn.E.SEC, 1);
        btnSair = new Btn("Sair", Btn.E.SEC, 0);
        base.add(criarTopo(), BorderLayout.NORTH);

        telas = new JPanel(cartoes);
        telas.setOpaque(false);
        landingScroll = rolavel(criarLanding());
        authScroll = rolavel(criarAuth());
        app = new JPanel(new BorderLayout());
        app.setOpaque(false);
        areaConteudo = new JPanel(new BorderLayout());
        areaConteudo.setOpaque(false);
        nav = criarNav();
        app.add(areaConteudo, BorderLayout.CENTER);
        app.add(nav, BorderLayout.SOUTH);
        telas.add(landingScroll, "landing");
        telas.add(authScroll, "auth");
        telas.add(app, "app");
        base.add(telas, BorderLayout.CENTER);

        add(base, JLayeredPane.DEFAULT_LAYER);
        modal.setVisible(false);
        add(modal, JLayeredPane.MODAL_LAYER);
        toast.setVisible(false);
        add(toast, JLayeredPane.POPUP_LAYER);

        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "fechar");
        getActionMap().put("fechar", new AbstractAction() { public void actionPerformed(ActionEvent e) { if (modal.isVisible()) fecharModal(); } });

        // anima o planeta da landing
        new Timer(40, e -> { if ("landing".equals(visivel) && planeta != null && isShowing()) planeta.repaint(); }).start();
    }

    @Override public Dimension getPreferredSize() { return new Dimension(390, 780); }

    @Override public void doLayout() {
        int w = getWidth(), h = getHeight();
        base.setBounds(0, 0, w, h);
        modal.setBounds(0, 0, w, h);
        if (toast.isVisible()) {
            Dimension d = toast.getPreferredSize();
            int rodape = "app".equals(visivel) ? nav.getHeight() : 0;
            toast.setBounds((w - d.width) / 2, h - rodape - 24 - d.height, d.width, d.height);
        }
    }

    String ler(String k) { return prefs == null ? null : prefs.get(k, null); }
    void gravar(String k, String v) { if (prefs == null) return; if (v == null) prefs.remove(k); else prefs.put(k, v); }

    // ================================================================ API
    static class ApiErro extends Exception {
        final int status;
        ApiErro(int status, String msg) { super(msg); this.status = status; }
    }

    Object chamar(String metodo, String caminho, Object corpo) throws ApiErro {
        HttpRequest.Builder rb = HttpRequest.newBuilder(URI.create(api + caminho))
                .timeout(Duration.ofSeconds(90)).header("Accept", "application/json");
        if (token != null) rb.header("Authorization", "Bearer " + token);
        if (corpo != null) {
            rb.header("Content-Type", "application/json");
            rb.method(metodo, HttpRequest.BodyPublishers.ofString(Json.escrever(corpo), StandardCharsets.UTF_8));
        } else {
            rb.method(metodo, HttpRequest.BodyPublishers.noBody());
        }
        HttpResponse<String> r;
        try {
            r = http.send(rb.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new ApiErro(0, "Não consegui falar com o servidor (" + api + "). Ele pode estar fora do ar ou ainda acordando. Espere 1 minuto e tente de novo.");
        }
        apiOnline = true;
        int st = r.statusCode();
        Object dados;
        try { dados = r.body() == null || r.body().isBlank() ? null : Json.ler(r.body()); }
        catch (Exception e) { throw new ApiErro(st, "A API respondeu algo inesperado (HTTP " + st + ")."); }
        if (st >= 400) {
            if (st == 401 && token != null) SwingUtilities.invokeLater(this::sair);
            String msg = S(dados, "erro");
            if (msg == null) msg = S(dados, "message");
            if (msg == null) msg = "Erro HTTP " + st;
            throw new ApiErro(st, msg);
        }
        return dados;
    }

    interface Tarefa<T> { T rodar() throws Exception; }

    /** Roda a chamada fora da thread da tela e devolve o resultado na thread da tela. */
    <T> void async(Tarefa<T> t, Consumer<T> ok, Consumer<Exception> erro) {
        pool.submit(() -> {
            try { T v = t.rodar(); SwingUtilities.invokeLater(() -> ok.accept(v)); }
            catch (Exception e) { SwingUtilities.invokeLater(() -> erro.accept(e)); }
        });
    }

    /** Varias chamadas em paralelo (como o Promise.all da web). */
    Object[] todos(List<Tarefa<Object>> ts) throws Exception {
        List<Future<Object>> fs = new ArrayList<>();
        for (Tarefa<Object> t : ts) fs.add(pool.submit(t::rodar));
        Object[] r = new Object[fs.size()];
        for (int i = 0; i < r.length; i++) {
            try { r[i] = fs.get(i).get(); }
            catch (ExecutionException e) { throw e.getCause() instanceof Exception ex ? ex : e; }
        }
        return r;
    }

    // ================================================================ utilidades
    static Object at(Object o, String... ks) {
        for (String k : ks) { if (!(o instanceof Map<?, ?> m)) return null; o = m.get(k); }
        return o;
    }
    static String S(Object o, String... ks) { Object v = at(o, ks); return v == null ? null : String.valueOf(v); }
    static long L(Object o, String... ks) { Object v = at(o, ks); return v instanceof Number n ? n.longValue() : -1; }
    static Double D(Object o, String... ks) { Object v = at(o, ks); return v instanceof Number n ? n.doubleValue() : null; }
    @SuppressWarnings("unchecked") static List<Object> LS(Object o, String... ks) { Object v = ks.length == 0 ? o : at(o, ks); return v instanceof List<?> l ? (List<Object>) l : List.of(); }
    @SuppressWarnings("unchecked") static Map<String, Object> M(Object o, String... ks) { Object v = ks.length == 0 ? o : at(o, ks); return v instanceof Map<?, ?> m ? (Map<String, Object>) m : null; }
    static String nz(String s, String padrao) { return s == null || s.isBlank() ? padrao : s; }
    static Map<String, Object> mapa(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }
    static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
    long meuId() { return L(usuario, "id"); }

    static final NumberFormat REAL = NumberFormat.getCurrencyInstance(Locale.of("pt", "BR"));
    static String dinheiro(Double v) { return v == null ? "a combinar" : REAL.format(v).replace('\u00a0', ' '); }
    /** Texto do valor do anuncio conforme a forma escolhida no menu (VALOR, A_COMBINAR ou TROCA). */
    static String valorAnuncio(Object s) {
        String m = S(s, "modalidade");
        if ("A_COMBINAR".equals(m)) return "🤝 A combinar";
        if ("TROCA".equals(m)) return "🔄 Troca" + (S(s, "troca") != null ? ": " + S(s, "troca") : "");
        return dinheiro(D(s, "preco"));
    }
    static LocalDateTime data(Object v) {
        try {
            if (v instanceof List<?> l && l.size() >= 3) {
                int[] p = new int[6];
                for (int i = 0; i < Math.min(6, l.size()); i++) p[i] = ((Number) l.get(i)).intValue();
                return LocalDateTime.of(p[0], p[1], p[2], p[3], p[4], p[5]);
            }
            if (v == null) return null;
            String s = v.toString();
            if (s.endsWith("Z") || s.matches(".*[+-]\\d\\d:\\d\\d$")) return OffsetDateTime.parse(s).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
            return LocalDateTime.parse(s);
        } catch (Exception e) { return null; }
    }
    static String dataBR(Object v) { LocalDateTime d = data(v); return d == null ? "" : d.format(DateTimeFormatter.ofPattern("dd/MM/yyyy, HH:mm")); }
    static String hora(Object v) { LocalDateTime d = data(v); return d == null ? "" : d.format(DateTimeFormatter.ofPattern("HH:mm")); }
    static final Map<String, String> NOME_STATUS = Map.of("SOLICITADA", "Solicitada", "ACEITA", "Aceita", "EM_ANDAMENTO", "Em andamento", "CONCLUIDA", "Concluída", "CANCELADA", "Cancelada");
    static String nomeStatus(String s) { return NOME_STATUS.getOrDefault(s, s); }
    static String msg(Exception e) { return e.getMessage() != null ? e.getMessage() : "Erro inesperado: " + e; }
    static String semRecursoNovo(Exception e) {
        return e instanceof ApiErro a && a.status == 404 && a.getMessage().toLowerCase().contains("rota")
                ? "A API publicada ainda é a versão antiga, sem comunidades. Faça o deploy da versão nova do backend (ou use --api=http://localhost:8080)."
                : msg(e);
    }

    static Graphics2D aa(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        return g2;
    }

    /** Quebra o texto em linhas que cabem na largura. */
    static List<String> quebrar(String t, FontMetrics fm, int larg) {
        List<String> out = new ArrayList<>();
        for (String par : (t == null ? "" : t).split("\n", -1)) {
            StringBuilder linha = new StringBuilder();
            for (String palavra : par.split(" ", -1)) {
                String tent = linha.length() == 0 ? palavra : linha + " " + palavra;
                if (fm.stringWidth(tent) <= larg) { linha.setLength(0); linha.append(tent); continue; }
                if (linha.length() > 0) { out.add(linha.toString()); linha.setLength(0); }
                String p = palavra;
                while (p.length() > 1 && fm.stringWidth(p) > larg) {
                    int n = p.length();
                    while (n > 1 && fm.stringWidth(p.substring(0, n)) > larg) n--;
                    out.add(p.substring(0, n));
                    p = p.substring(n);
                }
                linha.append(p);
            }
            out.add(linha.toString());
        }
        return out;
    }

    static Shape cantos(float x, float y, float w, float h, float tl, float tr, float br, float bl) {
        Path2D p = new Path2D.Float();
        p.moveTo(x + tl, y); p.lineTo(x + w - tr, y); p.quadTo(x + w, y, x + w, y + tr);
        p.lineTo(x + w, y + h - br); p.quadTo(x + w, y + h, x + w - br, y + h);
        p.lineTo(x + bl, y + h); p.quadTo(x, y + h, x, y + h - bl);
        p.lineTo(x, y + tl); p.quadTo(x, y, x + tl, y); p.closePath();
        return p;
    }

    /** Gradiente "135deg" do CSS (do canto de cima/esquerda para baixo/direita). */
    static Paint gradiente135(float w, float h, float[] fr, Color[] cores) {
        float cx = w / 2, cy = h / 2, len = (w + h) / (float) Math.sqrt(2) / 2, d = (float) Math.sqrt(0.5);
        return new LinearGradientPaint(cx - d * len, cy - d * len, cx + d * len, cy + d * len, fr, cores);
    }

    static void desenharLogo(Graphics2D g, float x, float y, float tam) {
        Shape r = new RoundRectangle2D.Float(x, y, tam, tam, tam * .44f, tam * .44f);
        if (LOGO != null) {
            Shape clip = g.getClip();
            g.clip(r);
            g.drawImage(LOGO, Math.round(x), Math.round(y), Math.round(tam), Math.round(tam), null);
            g.setClip(clip);
        } else {
            // sem a imagem: desenha um planeta com anel
            g.setPaint(gradiente135(tam, tam, new float[]{0, 1}, new Color[]{CIANO, AZUL_ESCURO}));
            g.translate(x, y);
            g.fill(new Ellipse2D.Float(tam * .18f, tam * .18f, tam * .64f, tam * .64f));
            g.setColor(ANEL);
            g.setStroke(new BasicStroke(Math.max(1.5f, tam * .05f)));
            g.draw(new Ellipse2D.Float(tam * .04f, tam * .4f, tam * .92f, tam * .22f));
            g.translate(-x, -y);
        }
    }

    // ================================================================ icones (mesmos desenhos SVG da web, 24x24)
    static void icone(Graphics2D g0, String nome, float x, float y, float tam, Color cor) {
        Graphics2D g = (Graphics2D) g0.create();
        g.translate(x, y);
        g.scale(tam / 24f, tam / 24f);
        g.setColor(cor);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (nome) {
            case "explorar" -> {
                g.draw(new RoundRectangle2D.Float(3, 7, 18, 13, 4, 4));
                Path2D p = new Path2D.Float();
                p.moveTo(9, 7); p.lineTo(9, 5); p.quadTo(9, 3, 11, 3); p.lineTo(13, 3); p.quadTo(15, 3, 15, 5); p.lineTo(15, 7);
                p.moveTo(3, 13); p.lineTo(21, 13);
                g.draw(p);
            }
            case "comunidades" -> {
                g.draw(new Ellipse2D.Float(5.5f, 4.5f, 7, 7));
                Path2D p = new Path2D.Float();
                p.moveTo(2.5, 20); p.curveTo(3.3, 16.5, 5.9, 14.5, 9, 14.5); p.curveTo(12.1, 14.5, 14.7, 16.5, 15.5, 20);
                p.moveTo(16, 13); p.curveTo(18.7, 13, 20.8, 14.6, 21.5, 17.5);
                g.draw(p);
                g.draw(new Ellipse2D.Float(14.5f, 4.5f, 5, 5));
            }
            case "chat" -> {
                Area a = new Area(new Ellipse2D.Float(5, 4, 16, 16));
                Path2D cauda = new Path2D.Float();
                cauda.moveTo(4, 20.5); cauda.lineTo(5.6, 14.6); cauda.lineTo(10.2, 18.9); cauda.closePath();
                a.add(new Area(cauda));
                g.draw(a);
            }
            case "perfil" -> {
                g.draw(new Ellipse2D.Float(8, 4, 8, 8));
                Path2D p = new Path2D.Float();
                p.moveTo(4, 21); p.curveTo(5, 17, 8.2, 15, 12, 15); p.curveTo(15.8, 15, 19, 17, 20, 21);
                g.draw(p);
            }
            case "voltar" -> {
                g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Path2D p = new Path2D.Float();
                p.moveTo(15, 5); p.lineTo(8, 12); p.lineTo(15, 19);
                g.draw(p);
            }
            case "seta" -> {
                Path2D p = new Path2D.Float();
                p.moveTo(7, 10); p.lineTo(12, 15); p.lineTo(17, 10);
                g.draw(p);
            }
            default -> { }
        }
        g.dispose();
    }

    // ================================================================ layouts
    static int largura(Container p) {
        int w = p.getWidth();
        if (w <= 0 && p.getParent() instanceof JViewport vp) w = vp.getWidth();
        if (w <= 0) w = 350;
        Insets in = p.getInsets();
        return Math.max(1, w - in.left - in.right);
    }
    static Dimension prefCom(Component c, int w) {
        if (c.getWidth() != w || c.getHeight() < 60) c.setSize(w, Math.max(c.getHeight(), 60));
        return c.getPreferredSize();
    }
    static boolean natural(Component c) { return c instanceof JComponent j && j.getClientProperty("natural") != null; }

    /** Empilha os filhos na vertical, cada um com a largura toda (ou a largura natural, se marcado). */
    static class ColunaLayout implements LayoutManager {
        final int gap;
        ColunaLayout(int gap) { this.gap = gap; }
        public void addLayoutComponent(String n, Component c) { }
        public void removeLayoutComponent(Component c) { }
        public Dimension minimumLayoutSize(Container p) { return preferredLayoutSize(p); }
        public Dimension preferredLayoutSize(Container p) {
            int w = largura(p), h = 0, n = 0;
            for (Component c : p.getComponents()) {
                if (!c.isVisible()) continue;
                if (n++ > 0) h += gap;
                h += natural(c) ? c.getPreferredSize().height : prefCom(c, w).height;
            }
            Insets in = p.getInsets();
            return new Dimension(w + in.left + in.right, h + in.top + in.bottom);
        }
        public void layoutContainer(Container p) {
            Insets in = p.getInsets();
            int w = largura(p), y = in.top;
            for (Component c : p.getComponents()) {
                if (!c.isVisible()) continue;
                if (natural(c)) {
                    Dimension d = c.getPreferredSize();
                    int cw = Math.min(d.width, w);
                    boolean centro = "centro".equals(((JComponent) c).getClientProperty("natural"));
                    c.setBounds(in.left + (centro ? (w - cw) / 2 : 0), y, cw, d.height);
                    y += d.height + gap;
                } else {
                    Dimension d = prefCom(c, w);
                    c.setBounds(in.left, y, w, d.height);
                    y += d.height + gap;
                }
            }
        }
    }

    /** Filhos lado a lado quebrando linha quando nao cabem (flex-wrap). */
    static class Fluxo implements LayoutManager {
        final int hg, vg;
        Fluxo(int hg, int vg) { this.hg = hg; this.vg = vg; }
        public void addLayoutComponent(String n, Component c) { }
        public void removeLayoutComponent(Component c) { }
        public Dimension minimumLayoutSize(Container p) { return preferredLayoutSize(p); }
        Dimension tam(Component c, int w) {
            Dimension d = c.getPreferredSize();
            if (d.width > w) d = new Dimension(w, d.height);
            return d;
        }
        public Dimension preferredLayoutSize(Container p) { return arrumar(p, false); }
        public void layoutContainer(Container p) { arrumar(p, true); }
        Dimension arrumar(Container p, boolean aplicar) {
            Insets in = p.getInsets();
            int w = largura(p), x = 0, y = 0, alturaLinha = 0, maxX = 0;
            List<Component> linha = new ArrayList<>();
            List<Component> vis = new ArrayList<>();
            for (Component c : p.getComponents()) if (c.isVisible()) vis.add(c);
            for (int i = 0; i <= vis.size(); i++) {
                Component c = i < vis.size() ? vis.get(i) : null;
                Dimension d = c == null ? null : tam(c, w);
                if (c == null || (x > 0 && x + d.width > w)) {
                    if (aplicar) {
                        int lx = 0;
                        for (Component l : linha) {
                            Dimension ld = tam(l, w);
                            l.setBounds(in.left + lx, in.top + y + (alturaLinha - ld.height) / 2, ld.width, ld.height);
                            lx += ld.width + hg;
                        }
                    }
                    maxX = Math.max(maxX, x - hg);
                    if (c == null) break;
                    y += alturaLinha + vg;
                    x = 0; alturaLinha = 0; linha.clear();
                }
                linha.add(c);
                x += d.width + hg;
                alturaLinha = Math.max(alturaLinha, d.height);
            }
            int h = vis.isEmpty() ? 0 : y + alturaLinha;
            int pw = p.getWidth() > 0 ? p.getWidth() : Math.max(0, maxX) + in.left + in.right;
            return new Dimension(pw, h + in.top + in.bottom);
        }
    }

    /** Filhos em uma linha; o marcado com "flex" ocupa o espaco que sobra. */
    static class Linha implements LayoutManager {
        final int gap;
        Linha(int gap) { this.gap = gap; }
        public void addLayoutComponent(String n, Component c) { }
        public void removeLayoutComponent(Component c) { }
        public Dimension minimumLayoutSize(Container p) { return preferredLayoutSize(p); }
        static boolean flex(Component c) { return c instanceof JComponent j && j.getClientProperty("flex") != null; }
        int larguraFlex(Container p, int w) {
            int fixo = 0, n = 0;
            for (Component c : p.getComponents()) {
                if (!c.isVisible()) continue;
                if (n++ > 0) fixo += gap;
                if (!flex(c)) fixo += c.getPreferredSize().width;
            }
            return Math.max(10, w - fixo);
        }
        public Dimension preferredLayoutSize(Container p) {
            int w = largura(p), fw = larguraFlex(p, w), h = 0;
            for (Component c : p.getComponents()) {
                if (!c.isVisible()) continue;
                h = Math.max(h, flex(c) ? prefCom(c, fw).height : c.getPreferredSize().height);
            }
            Insets in = p.getInsets();
            return new Dimension(w + in.left + in.right, h + in.top + in.bottom);
        }
        public void layoutContainer(Container p) {
            Insets in = p.getInsets();
            int w = largura(p), fw = larguraFlex(p, w), x = in.left;
            int H = p.getHeight() - in.top - in.bottom;
            for (Component c : p.getComponents()) {
                if (!c.isVisible()) continue;
                Dimension d = flex(c) ? prefCom(c, fw) : c.getPreferredSize();
                int cw = flex(c) ? fw : d.width, ch = Math.min(d.height, H);
                boolean alto = c instanceof JComponent j && j.getClientProperty("alto") != null;
                c.setBounds(x, in.top + (alto ? 0 : (H - ch) / 2), cw, ch);
                x += cw + gap;
            }
        }
    }

    static <T extends JComponent> T flex(T c) { c.putClientProperty("flex", true); return c; }
    static <T extends JComponent> T naturalC(T c, String modo) { c.putClientProperty("natural", modo); return c; }

    /** Painel vertical que acompanha a largura da rolagem. */
    static class Coluna extends JPanel implements Scrollable {
        Coluna(int gap) { super(new ColunaLayout(gap)); setOpaque(false); }
        Coluna pad(int t, int l, int b, int r) { setBorder(new EmptyBorder(t, l, b, r)); return this; }
        Coluna por(Component... cs) { for (Component c : cs) if (c != null) add(c); return this; }
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 18; }
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return Math.max(18, r.height - 40); }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
    }

    static JPanel painel(LayoutManager lm) { JPanel p = new JPanel(lm); p.setOpaque(false); return p; }
    static JPanel fluxo(int hg, int vg, Component... cs) { JPanel p = painel(new Fluxo(hg, vg)); for (Component c : cs) if (c != null) p.add(c); return p; }
    static JPanel fluxo(Component... cs) { return fluxo(8, 8, cs); }
    static JPanel linha(int gap, Component... cs) { JPanel p = painel(new Linha(gap)); for (Component c : cs) if (c != null) p.add(c); return p; }
    static Coluna margem(Component c, int t, int l, int b, int r) { return new Coluna(0).pad(t, l, b, r).por(c); }
    static JPanel duasColunas(Component a, Component b) { JPanel p = painel(new GridLayout(1, 2, 10, 0)); p.add(a); p.add(b); return p; }

    static JScrollPane rolavel(Component view) {
        JScrollPane sp = new JScrollPane(view, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.setBorder(null);
        sp.setViewportBorder(null);
        JScrollBar b = sp.getVerticalScrollBar();
        b.setUI(new BarraUI());
        b.setPreferredSize(new Dimension(8, 0));
        b.setOpaque(false);
        b.setUnitIncrement(18);
        return sp;
    }
    static void rolarTopo(JScrollPane sp) { SwingUtilities.invokeLater(() -> sp.getVerticalScrollBar().setValue(0)); }
    static void rolarFim(JScrollPane sp) {
        SwingUtilities.invokeLater(() -> SwingUtilities.invokeLater(() -> { JScrollBar b = sp.getVerticalScrollBar(); b.setValue(b.getMaximum()); }));
    }

    static class BarraUI extends BasicScrollBarUI {
        @Override protected void configureScrollBarColors() { thumbColor = new Color(130, 175, 255, 70); trackColor = new Color(0, 0, 0, 0); }
        @Override protected JButton createDecreaseButton(int o) { return zero(); }
        @Override protected JButton createIncreaseButton(int o) { return zero(); }
        static JButton zero() { JButton b = new JButton(); Dimension z = new Dimension(0, 0); b.setPreferredSize(z); b.setMinimumSize(z); b.setMaximumSize(z); return b; }
        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }
        @Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
            if (r.isEmpty()) return;
            Graphics2D g2 = aa(g);
            g2.setColor(thumbColor);
            g2.fill(new RoundRectangle2D.Float(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 6, 6));
            g2.dispose();
        }
    }

    /** Clique no componente e em todos os filhos (menos os que tem clique proprio). */
    static void clicavel(Component alvo, Runnable acao) {
        Caixa caixa = alvo instanceof Caixa cx ? cx : null;
        MouseAdapter m = new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) acao.run(); }
            @Override public void mouseEntered(MouseEvent e) { if (caixa != null) caixa.setHover(true); }
            @Override public void mouseExited(MouseEvent e) {
                if (caixa != null) SwingUtilities.invokeLater(() -> caixa.setHover(caixa.isShowing() && caixa.getMousePosition(true) != null));
            }
        };
        aplicarClique(alvo, m);
    }
    static void aplicarClique(Component c, MouseListener m) {
        if (c instanceof JComponent j && j.getClientProperty("clique") != null) return;
        c.addMouseListener(m);
        c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        if (c instanceof Container ct) for (Component f : ct.getComponents()) aplicarClique(f, m);
    }

    static void aoMudar(JTextComponent c, Runnable r) {
        c.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { r.run(); }
            public void removeUpdate(DocumentEvent e) { r.run(); }
            public void changedUpdate(DocumentEvent e) { r.run(); }
        });
    }
    static <T extends JTextComponent> T limitar(T c, int max) {
        if (c.getDocument() instanceof AbstractDocument d) d.setDocumentFilter(new DocumentFilter() {
            @Override public void insertString(FilterBypass fb, int off, String s, AttributeSet a) throws BadLocationException { replace(fb, off, 0, s, a); }
            @Override public void replace(FilterBypass fb, int off, int len, String s, AttributeSet a) throws BadLocationException {
                if (s == null) s = "";
                int sobra = max - (fb.getDocument().getLength() - len);
                if (sobra <= 0) return;
                fb.replace(off, len, s.length() > sobra ? s.substring(0, sobra) : s, a);
            }
        });
        return c;
    }

    // ================================================================ componentes visuais
    /** Fundo: ceu estrelado (o body::before da web). */
    static class Ceu extends JPanel {
        static final float[][] ESTRELAS = {{.12f, .18f, 1}, {.78f, .12f, 1}, {.33f, .72f, 1.5f}, {.62f, .44f, 1}, {.88f, .82f, 1}, {.06f, .90f, 1.5f},
                {.47f, .08f, 1}, {.93f, .38f, 1}, {.24f, .46f, 1}, {.70f, .92f, 1}, {.15f, .60f, 1}, {.55f, .27f, 1}, {.40f, .95f, 1}, {.83f, .55f, 1.5f}};
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            int w = getWidth(), h = getHeight();
            g2.setPaint(new GradientPaint(0, 0, ESPACO, 0, h, ESPACO2));
            g2.fillRect(0, 0, w, h);
            g2.setPaint(new RadialGradientPaint(new Point2D.Float(w * .85f, 0), Math.max(1, w * .7f), new float[]{0, 1}, new Color[]{new Color(47, 107, 255, 71), new Color(47, 107, 255, 0)}));
            g2.fillRect(0, 0, w, h);
            g2.setPaint(new RadialGradientPaint(new Point2D.Float(0, h), Math.max(1, w * .6f), new float[]{0, 1}, new Color[]{new Color(46, 230, 160, 31), new Color(46, 230, 160, 0)}));
            g2.fillRect(0, 0, w, h);
            for (float[] e : ESTRELAS) {
                g2.setColor(new Color(220, 232, 255, 220));
                g2.fill(new Ellipse2D.Float(e[0] * w, e[1] * h, e[2], e[2]));
            }
            g2.dispose();
        }
    }

    /** Painel arredondado (o .card / .caixa da web). */
    static class Caixa extends JPanel {
        Color fundo, fundo2, borda, topo;
        int raio;
        boolean hover;
        Caixa(LayoutManager lm, Color fundo, Color borda, int raio) { super(lm); this.fundo = fundo; this.borda = borda; this.raio = raio; setOpaque(false); }
        Caixa pad(int t, int l, int b, int r) { setBorder(new EmptyBorder(t, l, b, r)); return this; }
        Caixa por(Component... cs) { for (Component c : cs) if (c != null) add(c); return this; }
        void setHover(boolean h) { if (h != hover) { hover = h; repaint(); } }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            int w = getWidth(), h = getHeight();
            Shape r = new RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, raio * 2, raio * 2);
            if (hover) {
                for (int i = 6; i > 0; i -= 2) {
                    g2.setColor(new Color(25, 184, 255, 8));
                    g2.fill(new RoundRectangle2D.Float(-i / 2f, -i / 2f, w + i, h + i, raio * 2 + i, raio * 2 + i));
                }
            }
            if (fundo != null) {
                g2.setPaint(fundo2 != null ? new GradientPaint(0, 0, fundo, 0, h, fundo2) : fundo);
                g2.fill(r);
            }
            if (topo != null) {
                Shape clip = g2.getClip();
                g2.clip(r);
                g2.setColor(topo);
                g2.fillRect(0, 0, w, 3);
                g2.setClip(clip);
            }
            if (borda != null) {
                g2.setColor(hover ? new Color(25, 184, 255, 128) : borda);
                g2.draw(r);
            }
            g2.dispose();
        }
    }

    /** Botao em forma de pilula (.btn, .btn.azul, .btn.sec, .btn.perigo, .link). */
    static class Btn extends JButton {
        enum E { PRIM, AZUL, SEC, PERIGO, LINK }
        final E e;
        boolean sobre;
        Btn(String t, E e, int tam) {
            super(t);
            this.e = e;
            setContentAreaFilled(false); setBorderPainted(false); setFocusPainted(false); setOpaque(false);
            setFont(F(Font.BOLD, e == E.LINK ? 15 : tam == 0 ? 14 : tam == 2 ? 17 : 15));
            setBorder(e == E.LINK ? new EmptyBorder(0, 0, 0, 0) : tam == 0 ? new EmptyBorder(7, 14, 7, 14) : tam == 2 ? new EmptyBorder(14, 28, 14, 28) : new EmptyBorder(10, 20, 10, 20));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            putClientProperty("natural", "esq");
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent ev) { sobre = true; repaint(); }
                @Override public void mouseExited(MouseEvent ev) { sobre = false; repaint(); }
            });
        }
        Btn cheio() { putClientProperty("natural", null); return this; }
        Btn ao(Runnable r) { addActionListener(ev -> r.run()); return this; }
        @Override public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            Insets in = getInsets();
            return new Dimension(fm.stringWidth(getText()) + in.left + in.right, fm.getHeight() + in.top + in.bottom);
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            if (!isEnabled()) g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, .5f));
            int w = getWidth(), h = getHeight();
            boolean ativo = sobre && isEnabled();
            Shape pilula = new RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, h, h);
            Color txt;
            switch (e) {
                case PRIM -> {
                    g2.setPaint(new GradientPaint(0, 0, ANEL, w, 0, CIANO)); g2.fill(pilula);
                    if (ativo) { g2.setColor(new Color(255, 255, 255, 30)); g2.fill(pilula); }
                    txt = TEXTO_ESCURO;
                }
                case AZUL -> {
                    g2.setPaint(new GradientPaint(0, 0, AZUL_ESCURO, w, 0, AZUL)); g2.fill(pilula);
                    if (ativo) { g2.setColor(new Color(255, 255, 255, 30)); g2.fill(pilula); }
                    txt = Color.WHITE;
                }
                case SEC -> {
                    g2.setColor(new Color(255, 255, 255, ativo ? 20 : 10)); g2.fill(pilula);
                    g2.setColor(ativo ? new Color(130, 175, 255, 110) : LINHA); g2.draw(pilula);
                    txt = TEXTO;
                }
                case PERIGO -> { g2.setColor(ERRO); g2.draw(pilula); txt = ERRO; }
                default -> txt = ativo ? TEXTO : CIANO;
            }
            g2.setFont(getFont());
            g2.setColor(txt);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(getText(), (w - fm.stringWidth(getText())) / 2f, (h - fm.getHeight()) / 2f + fm.getAscent());
            g2.dispose();
        }
    }

    /** Texto que quebra linha sozinho. */
    static class Texto extends JTextArea {
        Texto(String t, Font f, Color c) {
            super(t == null ? "" : t);
            setFont(f); setForeground(c);
            setLineWrap(true); setWrapStyleWord(true);
            setEditable(false); setFocusable(false); setOpaque(false);
            setBorder(null); setHighlighter(null);
            setCursor(Cursor.getDefaultCursor());
        }
    }

    /** Texto com trechos em negrito/cores diferentes (os <b> da web). */
    static class Rico extends JTextPane {
        final Font base;
        Rico(Font f) {
            base = f;
            setEditable(false); setFocusable(false); setOpaque(false); setBorder(null); setHighlighter(null);
            setMargin(new Insets(0, 0, 0, 0));
            setCursor(Cursor.getDefaultCursor());
        }
        Rico t(String s, Color cor, boolean negrito) { return t(s, cor, negrito, base.getSize2D()); }
        Rico t(String s, Color cor, boolean negrito, float tam) {
            SimpleAttributeSet a = new SimpleAttributeSet();
            StyleConstants.setFontFamily(a, base.getFamily());
            StyleConstants.setFontSize(a, Math.round(tam));
            StyleConstants.setBold(a, negrito);
            StyleConstants.setForeground(a, cor);
            try { getStyledDocument().insertString(getStyledDocument().getLength(), s == null ? "" : s, a); } catch (BadLocationException ignorado) { }
            return this;
        }
    }

    /** Texto centralizado (mensagens de "Carregando..." e de lista vazia). */
    static class TextoCentro extends JComponent {
        final String txt; final Font f; final Color cor; final int py, px;
        TextoCentro(String t, Font f, Color cor, int py, int px) { this.txt = t; this.f = f; this.cor = cor; this.py = py; this.px = px; }
        List<String> linhas() { int w = (getWidth() > 0 ? getWidth() : 330) - 2 * px; return quebrar(txt, getFontMetrics(f), Math.max(40, w)); }
        @Override public Dimension getPreferredSize() {
            return new Dimension(getWidth() > 0 ? getWidth() : 330, linhas().size() * getFontMetrics(f).getHeight() + 2 * py);
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            g2.setFont(f); g2.setColor(cor);
            FontMetrics fm = g2.getFontMetrics();
            int y = py + fm.getAscent();
            for (String l : linhas()) { g2.drawString(l, (getWidth() - fm.stringWidth(l)) / 2f, y); y += fm.getHeight(); }
            g2.dispose();
        }
    }

    /** Etiqueta em pilula (.selo e .tag-com). */
    static class Selo extends JLabel {
        final Color fundo, borda;
        Selo(String t, Color fundo, Color cor, Color borda) {
            super(t);
            this.fundo = fundo; this.borda = borda;
            Map<TextAttribute, Object> at = new HashMap<>();
            at.put(TextAttribute.TRACKING, 0.06f);
            setFont(F(Font.BOLD, 12).deriveFont(at));
            setForeground(cor);
            setBorder(new EmptyBorder(3, 10, 3, 10));
            putClientProperty("natural", "esq");
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            Shape p = new RoundRectangle2D.Float(.5f, .5f, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
            g2.setColor(fundo); g2.fill(p);
            if (borda != null) { g2.setColor(borda); g2.draw(p); }
            g2.dispose();
            super.paintComponent(g);
        }
    }
    static Selo selo(String tipo) {
        if ("PEDIDO".equals(tipo)) return new Selo("PEDIDO", VERDE_CLARO, VERDE, null);
        return new Selo(tipo == null ? "" : tipo, AZUL_CLARO, CIANO, null);
    }
    static Selo seloStatus(String st) { return new Selo(nomeStatus(st), new Color(255, 255, 255, 20), TEXTO, null); }

    /** Bolinha com a inicial do nome (cor tirada do nome, igual a web). */
    static class Avatar extends JComponent {
        final String nome; final int tam;
        Avatar(String nome, int tam) { this.nome = nome == null ? "?" : nome; this.tam = tam; putClientProperty("natural", "esq"); }
        @Override public Dimension getPreferredSize() { return new Dimension(tam, tam); }
        static Color hsl(float h, float s, float l) {
            float c = (1 - Math.abs(2 * l - 1)) * s, x = c * (1 - Math.abs((h / 60f) % 2 - 1)), m = l - c / 2;
            float r, g, b;
            if (h < 60) { r = c; g = x; b = 0; } else if (h < 120) { r = x; g = c; b = 0; } else if (h < 180) { r = 0; g = c; b = x; }
            else if (h < 240) { r = 0; g = x; b = c; } else if (h < 300) { r = x; g = 0; b = c; } else { r = c; g = 0; b = x; }
            return new Color(Math.min(1, r + m), Math.min(1, g + m), Math.min(1, b + m));
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            int h = 0;
            for (int cp : nome.codePoints().toArray()) h = (h * 31 + Character.toChars(cp)[0]) % 360;
            g2.setPaint(gradiente135(tam, tam, new float[]{0, 1}, new Color[]{hsl(h, .8f, .55f), hsl((h + 50) % 360, .8f, .40f)}));
            g2.fill(new Ellipse2D.Float(0, 0, tam, tam));
            String l = nome.trim().isEmpty() ? "?" : nome.trim().substring(0, 1).toUpperCase();
            g2.setFont(F(Font.BOLD, tam * .4f));
            g2.setColor(Color.WHITE);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(l, (tam - fm.stringWidth(l)) / 2f, (tam - fm.getHeight()) / 2f + fm.getAscent());
            g2.dispose();
        }
    }

    // ---------------------------------------------------------------- campos de formulario
    static void estiloCampo(JTextComponent c) {
        c.setOpaque(false);
        c.setForeground(TEXTO); c.setCaretColor(TEXTO);
        c.setSelectionColor(new Color(47, 107, 255, 160)); c.setSelectedTextColor(Color.WHITE);
        c.setFont(F(Font.PLAIN, 16));
        c.setBorder(new EmptyBorder(10, 12, 10, 12));
        c.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { c.repaint(); }
            @Override public void focusLost(FocusEvent e) { c.repaint(); }
        });
    }
    static void fundoCampo(Graphics g, JComponent c) {
        Graphics2D g2 = aa(g);
        g2.setColor(CAMPO);
        g2.fill(new RoundRectangle2D.Float(0, 0, c.getWidth(), c.getHeight(), 24, 24));
        g2.dispose();
    }
    static void bordaCampo(Graphics g, JComponent c, boolean foco) {
        Graphics2D g2 = aa(g);
        int w = c.getWidth(), h = c.getHeight();
        if (foco) {
            g2.setColor(new Color(25, 184, 255, 55));
            g2.setStroke(new BasicStroke(3));
            g2.draw(new RoundRectangle2D.Float(1.5f, 1.5f, w - 3, h - 3, 22, 22));
        }
        g2.setStroke(new BasicStroke(1));
        g2.setColor(foco ? CIANO : LINHA);
        g2.draw(new RoundRectangle2D.Float(.5f, .5f, w - 1, h - 1, 24, 24));
        g2.dispose();
    }
    static void dicaCampo(Graphics g, JTextComponent c, String dica) {
        if (dica == null || dica.isEmpty() || c.getDocument().getLength() > 0) return;
        Graphics2D g2 = aa(g);
        g2.setFont(c.getFont());
        g2.setColor(new Color(159, 178, 217, 140));
        Insets in = c.getInsets();
        g2.drawString(dica, in.left, in.top + g2.getFontMetrics().getAscent());
        g2.dispose();
    }
    static class Campo extends JTextField {
        final String dica;
        Campo(String dica) { this.dica = dica; estiloCampo(this); }
        @Override protected void paintComponent(Graphics g) { fundoCampo(g, this); super.paintComponent(g); dicaCampo(g, this, dica); }
        @Override protected void paintBorder(Graphics g) { bordaCampo(g, this, hasFocus()); }
    }
    static class Senha extends JPasswordField {
        Senha() { estiloCampo(this); }
        @Override protected void paintComponent(Graphics g) { fundoCampo(g, this); super.paintComponent(g); }
        @Override protected void paintBorder(Graphics g) { bordaCampo(g, this, hasFocus()); }
    }
    static class AreaTexto extends JTextArea {
        final String dica;
        AreaTexto(String dica) {
            this.dica = dica;
            estiloCampo(this);
            setLineWrap(true); setWrapStyleWord(true);
            aoMudar(this, this::revalidate);
        }
        @Override public Dimension getPreferredSize() { Dimension d = super.getPreferredSize(); d.height = Math.max(d.height, 80); return d; }
        @Override protected void paintComponent(Graphics g) { fundoCampo(g, this); super.paintComponent(g); dicaCampo(g, this, dica); }
        @Override protected void paintBorder(Graphics g) { bordaCampo(g, this, hasFocus()); }
    }

    /** Menu suspenso (select) com a cara do tema. */
    static class Escolha extends JComboBox<String> {
        final List<String> valores = new ArrayList<>();
        Escolha() {
            setOpaque(false);
            setForeground(TEXTO); setBackground(PAINEL_FORTE);
            setFont(F(Font.PLAIN, 16));
            setBorder(new EmptyBorder(4, 6, 4, 6));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setUI(new BasicComboBoxUI() {
                @Override protected JButton createArrowButton() {
                    JButton b = new JButton() {
                        @Override protected void paintComponent(Graphics g) { Graphics2D g2 = aa(g); icone(g2, "seta", (getWidth() - 18) / 2f, (getHeight() - 18) / 2f, 18, CINZA); g2.dispose(); }
                    };
                    b.setContentAreaFilled(false); b.setBorderPainted(false); b.setFocusPainted(false); b.setOpaque(false);
                    b.setBorder(new EmptyBorder(0, 0, 0, 0));
                    return b;
                }
                @Override public void paintCurrentValueBackground(Graphics g, Rectangle r, boolean f) { }
                @Override protected ComboPopup createPopup() {
                    BasicComboPopup p = (BasicComboPopup) super.createPopup();
                    p.setBorder(BorderFactory.createLineBorder(new Color(60, 85, 150)));
                    return p;
                }
            });
            setRenderer(new DefaultListCellRenderer() {
                @Override public Component getListCellRendererComponent(JList<?> list, Object v, int i, boolean sel, boolean foco) {
                    super.getListCellRendererComponent(list, v, i, sel, foco);
                    list.setBackground(PAINEL_FORTE);
                    setFont(F(Font.PLAIN, 15));
                    setBorder(new EmptyBorder(6, 8, 6, 8));
                    setForeground(TEXTO);
                    setBackground(sel ? AZUL : PAINEL_FORTE);
                    setOpaque(i >= 0);
                    return this;
                }
            });
        }
        Escolha op(String valor, String rotulo) { valores.add(valor); addItem(rotulo); return this; }
        String valor() { int i = getSelectedIndex(); return i < 0 ? null : valores.get(i); }
        void selecionar(String v) { int i = valores.indexOf(v); if (i >= 0) setSelectedIndex(i); }
        @Override protected void paintComponent(Graphics g) { fundoCampo(g, this); super.paintComponent(g); }
        @Override protected void paintBorder(Graphics g) { bordaCampo(g, this, isPopupVisible()); }
    }

    /** Abas em pilula (.abas). */
    static class Abas extends JPanel {
        final List<Aba> abas = new ArrayList<>();
        Abas() { super(new FlowLayout(FlowLayout.LEFT, 0, 0)); setOpaque(false); setBorder(new EmptyBorder(3, 3, 3, 3)); putClientProperty("natural", "esq"); }
        Abas aba(String t, Color corAtiva, Runnable r) {
            Aba a = new Aba(t, corAtiva);
            int i = abas.size();
            abas.add(a);
            add(a);
            clicavel(a, () -> { ativar(i); r.run(); });
            return this;
        }
        void ativar(int i) { for (int k = 0; k < abas.size(); k++) { abas.get(k).ativo = k == i; abas.get(k).repaint(); } }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            Shape p = new RoundRectangle2D.Float(.5f, .5f, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
            g2.setColor(CAMPO); g2.fill(p);
            g2.setColor(LINHA); g2.draw(p);
            g2.dispose();
        }
        static class Aba extends JComponent {
            final String t; final Color cor; boolean ativo;
            Aba(String t, Color cor) { this.t = t; this.cor = cor; setFont(F(Font.BOLD, 15)); }
            @Override public Dimension getPreferredSize() { FontMetrics fm = getFontMetrics(getFont()); return new Dimension(fm.stringWidth(t) + 28, fm.getHeight() + 16); }
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = aa(g);
                int w = getWidth(), h = getHeight();
                if (ativo) {
                    Shape p = new RoundRectangle2D.Float(0, 0, w, h, h, h);
                    g2.setPaint(cor == null ? new GradientPaint(0, 0, AZUL_ESCURO, w, 0, AZUL) : cor);
                    g2.fill(p);
                }
                g2.setFont(getFont());
                g2.setColor(ativo ? (cor == null ? Color.WHITE : TEXTO_ESCURO) : CINZA);
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(t, (w - fm.stringWidth(t)) / 2f, (h - fm.getHeight()) / 2f + fm.getAscent());
                g2.dispose();
            }
        }
    }

    /** Item da barra de navegacao de baixo. */
    class ItemNav extends JComponent {
        final String id, rotulo; boolean ativo;
        ItemNav(String id, String rotulo) {
            this.id = id; this.rotulo = rotulo;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            clicavel(this, () -> { if ("comunidades".equals(id)) comunidadeAberta = null; ir(id); });
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            Font f = F(Font.BOLD, 11.5f);
            g2.setFont(f);
            FontMetrics fm = g2.getFontMetrics();
            int cw = Math.max(22, fm.stringWidth(rotulo)) + 16, ch = 22 + 2 + fm.getHeight() + 12;
            int x = (getWidth() - cw) / 2, y = (getHeight() - ch) / 2;
            if (ativo) { g2.setColor(AZUL_CLARO); g2.fill(new RoundRectangle2D.Float(x, y, cw, ch, 24, 24)); }
            Color c = ativo ? CIANO : CINZA;
            icone(g2, id, (getWidth() - 22) / 2f, y + 6, 22, c);
            g2.setColor(c);
            g2.drawString(rotulo, (getWidth() - fm.stringWidth(rotulo)) / 2f, y + 6 + 22 + 2 + fm.getAscent());
            g2.dispose();
        }
    }

    /** Planeta animado da landing (logo flutuando e orbita girando). */
    static class Planeta extends JComponent {
        Planeta() { putClientProperty("natural", "centro"); }
        @Override public Dimension getPreferredSize() { return new Dimension(260, 260); }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            float s = Math.min(getWidth(), getHeight());
            float ox = (getWidth() - s) / 2;
            double t = System.currentTimeMillis() / 1000.0;
            g2.setPaint(new RadialGradientPaint(new Point2D.Float(ox + s / 2, s / 2), s * .45f, new float[]{0, 1}, new Color[]{new Color(25, 184, 255, 90), new Color(25, 184, 255, 0)}));
            g2.fill(new Ellipse2D.Float(ox, 0, s, s));
            // orbita tracejada girando (60s por volta)
            double ang = (t % 60) / 60 * Math.PI * 2;
            g2.setColor(new Color(130, 175, 255, 77));
            g2.setStroke(new BasicStroke(1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, new float[]{4, 4}, (float) (ang * s / 2)));
            g2.draw(new Ellipse2D.Float(ox + .5f, .5f, s - 1, s - 1));
            float px = (float) (ox + s / 2 - Math.cos(ang) * (s / 2)), py = (float) (s / 2 - Math.sin(ang) * (s / 2));
            for (int i = 4; i > 0; i--) { g2.setColor(new Color(46, 230, 160, 25)); g2.fill(new Ellipse2D.Float(px - 6 - i * 2, py - 6 - i * 2, 12 + i * 4, 12 + i * 4)); }
            g2.setColor(ANEL);
            g2.fill(new Ellipse2D.Float(px - 6, py - 6, 12, 12));
            // logo flutuando (6s)
            float tam = s * .72f, dy = (float) (Math.sin(t / 6 * Math.PI * 2) * 5 - 5);
            float lx = ox + (s - tam) / 2, ly = (s - tam) / 2 + dy;
            g2.setColor(new Color(0, 0, 0, 40));
            for (int i = 1; i <= 4; i++) g2.fill(new RoundRectangle2D.Float(lx - i, ly + 12 - i + i * 2, tam + i * 2, tam + i * 2, tam * .44f, tam * .44f));
            desenharLogo(g2, lx, ly, tam);
            g2.dispose();
        }
    }

    /** Titulo grande com o trecho em gradiente (o <em> do h1 da web). */
    static class TituloGradiente extends JComponent {
        final String antes, em, depois; final Font f;
        TituloGradiente(String antes, String em, String depois, Font f) { this.antes = antes; this.em = em; this.depois = depois; this.f = f; }
        record Palavra(String t, boolean em) { }
        List<List<Palavra>> linhas() {
            List<Palavra> ps = new ArrayList<>();
            for (String p : antes.trim().split(" ")) ps.add(new Palavra(p, false));
            for (String p : em.trim().split(" ")) ps.add(new Palavra(p, true));
            for (String p : depois.trim().split(" ")) if (!p.isEmpty()) ps.add(new Palavra(p, false));
            FontMetrics fm = getFontMetrics(f);
            int w = getWidth() > 0 ? getWidth() : 350, x = 0, esp = fm.stringWidth(" ");
            List<List<Palavra>> out = new ArrayList<>();
            List<Palavra> atual = new ArrayList<>();
            for (Palavra p : ps) {
                int pw = fm.stringWidth(p.t);
                if (x > 0 && x + pw > w) { out.add(atual); atual = new ArrayList<>(); x = 0; }
                atual.add(p);
                x += pw + esp;
            }
            out.add(atual);
            return out;
        }
        @Override public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(f);
            return new Dimension(getWidth() > 0 ? getWidth() : 350, (int) (linhas().size() * fm.getHeight() * 1.05) + 8);
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            g2.setFont(f);
            FontMetrics fm = g2.getFontMetrics();
            int esp = fm.stringWidth(" "), y = fm.getAscent();
            for (List<Palavra> l : linhas()) {
                int x = 0, ini = -1, fim = -1;
                for (Palavra p : l) { int pw = fm.stringWidth(p.t); if (p.em) { if (ini < 0) ini = x; fim = x + pw; } x += pw + esp; }
                x = 0;
                for (Palavra p : l) {
                    if (p.em) g2.setPaint(new GradientPaint(ini, 0, CIANO, Math.max(ini + 1, fim), 0, ANEL));
                    else g2.setColor(TEXTO);
                    g2.drawString(p.t, x, y);
                    x += fm.stringWidth(p.t) + esp;
                }
                y += (int) (fm.getHeight() * 1.05);
            }
            g2.dispose();
        }
    }

    /** Balao de mensagem do chat. tipo: 0 = outra pessoa, 1 = eu, 2 = aviso do sistema. */
    static class Balao extends JComponent {
        static final int PX = 13, PY = 8;
        final String txt, rodape; final int tipo;
        final Font f = F(Font.PLAIN, 15.5f), fr = F(Font.PLAIN, 11.5f), fs = F(Font.PLAIN, 13);
        Balao(String txt, String rodape, int tipo) { this.txt = txt == null ? "" : txt; this.rodape = rodape; this.tipo = tipo; }
        int maxLarg() { return (int) ((getWidth() > 0 ? getWidth() : 330) * (tipo == 2 ? .9 : .75)); }
        Font fonte() { return tipo == 2 ? fs : f; }
        List<String> linhas() { return quebrar(txt, getFontMetrics(fonte()), maxLarg() - 2 * PX - 2); }
        int largBalao(List<String> ls) {
            FontMetrics fm = getFontMetrics(fonte());
            int m = 0;
            for (String l : ls) m = Math.max(m, fm.stringWidth(l));
            if (rodape != null) m = Math.max(m, getFontMetrics(fr).stringWidth(rodape));
            return Math.min(maxLarg(), m + 2 * PX + 2);
        }
        @Override public Dimension getPreferredSize() {
            int h = linhas().size() * getFontMetrics(fonte()).getHeight() + 2 * PY + (rodape != null ? getFontMetrics(fr).getHeight() + 2 : 0);
            return new Dimension(getWidth() > 0 ? getWidth() : 330, h);
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            List<String> ls = linhas();
            int bw = largBalao(ls), h = getHeight(), w = getWidth();
            int x = tipo == 1 ? w - bw - 1 : tipo == 2 ? (w - bw) / 2 : 0;
            if (tipo == 1) {
                g2.setPaint(new GradientPaint(x, 0, AZUL_ESCURO, x + bw, h, AZUL));
                g2.fill(cantos(x, 0, bw, h - 1, 18, 18, 6, 18));
            } else if (tipo == 0) {
                Shape s = cantos(x + .5f, .5f, bw, h - 1.5f, 18, 18, 18, 6);
                g2.setColor(new Color(255, 255, 255, 20)); g2.fill(s);
                g2.setColor(LINHA); g2.draw(s);
            }
            Color cor = tipo == 1 ? Color.WHITE : tipo == 2 ? CINZA : TEXTO;
            g2.setFont(fonte());
            FontMetrics fm = g2.getFontMetrics();
            int y = PY + fm.getAscent();
            for (String l : ls) {
                g2.setColor(cor);
                float lx = tipo == 2 ? (w - fm.stringWidth(l)) / 2f : x + PX + 1;
                g2.drawString(l, lx, y);
                y += fm.getHeight();
            }
            if (rodape != null) {
                g2.setFont(fr);
                g2.setColor(alfa(cor, 180));
                g2.drawString(rodape, x + PX + 1, y - fm.getAscent() + 2 + g2.getFontMetrics().getAscent());
            }
            g2.dispose();
        }
    }

    /** Aviso rapido no rodape (.toast). */
    static class Toast extends JComponent {
        String txt = "";
        final Font f = F(Font.BOLD, 15);
        Timer some;
        @Override public Dimension getPreferredSize() { FontMetrics fm = getFontMetrics(f); return new Dimension(fm.stringWidth(txt) + 36, fm.getHeight() + 20); }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            g2.setColor(Color.WHITE);
            g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), getHeight(), getHeight()));
            g2.setFont(f); g2.setColor(TEXTO_ESCURO);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(txt, 18, (getHeight() - fm.getHeight()) / 2f + fm.getAscent());
            g2.dispose();
        }
    }

    /** Janela por cima de tudo (.fundo + .janela). */
    class Modal extends JPanel {
        final Coluna envolve = new Coluna(0);
        final Caixa janela = new Caixa(null, JANELA_TOPO, LINHA, 20);
        final Coluna corpo = new Coluna(0);
        final JLabel fechar = new JLabel("×");
        final JScrollPane sp;
        Modal() {
            super(new BorderLayout());
            setOpaque(false);
            janela.fundo2 = PAINEL_FORTE;
            fechar.setFont(F(Font.PLAIN, 28));
            fechar.setForeground(CINZA);
            fechar.putClientProperty("clique", true);
            fechar.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            fechar.addMouseListener(new MouseAdapter() { @Override public void mouseClicked(MouseEvent e) { fecharModal(); } });
            janela.setLayout(new LayoutManager() {
                public void addLayoutComponent(String n, Component c) { }
                public void removeLayoutComponent(Component c) { }
                public Dimension minimumLayoutSize(Container p) { return preferredLayoutSize(p); }
                public Dimension preferredLayoutSize(Container p) {
                    Insets in = p.getInsets();
                    int w = largura(p);
                    return new Dimension(w + in.left + in.right, prefCom(corpo, w).height + in.top + in.bottom);
                }
                public void layoutContainer(Container p) {
                    Insets in = p.getInsets();
                    corpo.setBounds(in.left, in.top, p.getWidth() - in.left - in.right, p.getHeight() - in.top - in.bottom);
                    Dimension d = fechar.getPreferredSize();
                    fechar.setBounds(p.getWidth() - 14 - d.width, 4, d.width, d.height);
                }
            });
            janela.add(fechar);
            janela.add(corpo);
            janela.addMouseListener(new MouseAdapter() { });
            envolve.pad(28, 12, 28, 12).por(janela);
            sp = rolavel(envolve);
            add(sp, BorderLayout.CENTER);
            MouseAdapter fora = new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), envolve);
                    if (!janela.getBounds().contains(p)) fecharModal();
                }
            };
            envolve.addMouseListener(fora);
            sp.getViewport().addMouseListener(fora);
            addMouseListener(fora);
        }
        void mostrar(Component c, boolean estreita) {
            corpo.removeAll();
            corpo.add(c);
            int p = estreita ? 16 : 24;
            janela.setBorder(new EmptyBorder(p, p, p, p));
            setVisible(true);
            revalidate(); repaint();
            rolarTopo(sp);
        }
        @Override protected void paintComponent(Graphics g) { g.setColor(new Color(2, 6, 22, 191)); g.fillRect(0, 0, getWidth(), getHeight()); }
    }

    // ---------------------------------------------------------------- atalhos de texto
    static Texto h2(String t) { return new Texto(t, FT(23), TEXTO); }
    static Texto h3(String t) { return new Texto(t, F(Font.BOLD, 18.5f), TEXTO); }
    static Texto p(String t) { return new Texto(t, F(Font.PLAIN, 16), CINZA); }
    static Texto meta(String t) { return new Texto(t, F(Font.PLAIN, 14.5f), CINZA); }
    static Texto erroTexto() { Texto t = new Texto("", F(Font.BOLD, 15), ERRO); t.setBorder(new EmptyBorder(10, 0, 0, 0)); return t; }
    static Rico rico() { return new Rico(F(Font.PLAIN, 14.5f)); }
    static JLabel rotulo(String t) { JLabel l = new JLabel(t); l.setFont(F(Font.BOLD, 14.5f)); l.setForeground(CINZA); l.setBorder(new EmptyBorder(12, 0, 4, 0)); return l; }
    static JLabel rotuloSimples(String t, Font f, Color c) { JLabel l = new JLabel(t); l.setFont(f); l.setForeground(c); return l; }
    static Coluna campo(String rotulo, Component c) { return new Coluna(0).por(rotulo(rotulo), c); }
    static TextoCentro vazio(String t) { return new TextoCentro(t, F(Font.PLAIN, 16), CINZA, 36, 16); }
    static TextoCentro falha(Exception e) { return new TextoCentro(msg(e), F(Font.BOLD, 16), ERRO, 36, 16); }
    static Caixa caixaAviso(Component c) {
        return new Caixa(new ColunaLayout(0), new Color(46, 230, 160, 20), new Color(46, 230, 160, 89), 14).pad(14, 16, 14, 16).por(c);
    }
    static Caixa card(Color topo) { Caixa c = new Caixa(new ColunaLayout(0), PAINEL, LINHA, 18).pad(18, 18, 18, 18); c.topo = topo; return c; }
    /** Titulo da tela com um botao a direita; se nao couber, o botao desce (flex-wrap da web). */
    static JPanel tituloTela(String titulo, Component direita) {
        JLabel h = rotuloSimples(titulo, FT(23), TEXTO);
        JPanel p = painel(new LayoutManager() {
            public void addLayoutComponent(String n, Component c) { }
            public void removeLayoutComponent(Component c) { }
            public Dimension minimumLayoutSize(Container c) { return preferredLayoutSize(c); }
            boolean cabe(Container c) { return h.getPreferredSize().width + 12 + direita.getPreferredSize().width <= largura(c); }
            public Dimension preferredLayoutSize(Container c) {
                Dimension a = h.getPreferredSize(), b = direita.getPreferredSize();
                Insets in = c.getInsets();
                int alt = cabe(c) ? Math.max(a.height, b.height) : a.height + 8 + b.height;
                return new Dimension(largura(c) + in.left + in.right, alt + in.top + in.bottom);
            }
            public void layoutContainer(Container c) {
                Insets in = c.getInsets();
                Dimension a = h.getPreferredSize(), b = direita.getPreferredSize();
                int w = largura(c);
                if (cabe(c)) {
                    int alt = Math.max(a.height, b.height);
                    h.setBounds(in.left, in.top + (alt - a.height) / 2, a.width, a.height);
                    direita.setBounds(in.left + w - b.width, in.top + (alt - b.height) / 2, b.width, b.height);
                } else {
                    h.setBounds(in.left, in.top, Math.min(w, a.width), a.height);
                    direita.setBounds(in.left, in.top + a.height + 8, b.width, b.height);
                }
            }
        });
        p.add(h);
        p.add(direita);
        p.setBorder(new EmptyBorder(0, 0, 16, 0));
        return p;
    }

    // ================================================================ estrutura: topo, landing, autenticacao, menu
    JPanel criarTopo() {
        JPanel topo = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(new Color(4, 10, 36, 245)); g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(LINHA); g.fillRect(0, getHeight() - 1, getWidth(), 1);
            }
        };
        topo.setPreferredSize(new Dimension(390, 56));
        topo.setBorder(new EmptyBorder(0, 20, 0, 20));
        JComponent logo = new JComponent() {
            final Font f = FT(18);
            @Override public Dimension getPreferredSize() { FontMetrics fm = getFontMetrics(f); return new Dimension(32 + 10 + fm.stringWidth("NetUni") + 4, 56); }
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = aa(g);
                int y = (getHeight() - 32) / 2;
                g2.setColor(new Color(25, 184, 255, 30));
                g2.fill(new Ellipse2D.Float(-3, y - 3, 38, 38));
                desenharLogo(g2, 0, y, 32);
                g2.setFont(f);
                FontMetrics fm = g2.getFontMetrics();
                float by = (getHeight() - fm.getHeight()) / 2f + fm.getAscent();
                g2.setColor(TEXTO); g2.drawString("Net", 42, by);
                g2.setColor(ANEL); g2.drawString("Uni", 42 + fm.stringWidth("Net"), by);
                g2.dispose();
            }
        };
        clicavel(logo, () -> { if (token != null && usuario != null) ir("explorar"); else mostrar("landing"); });
        topo.add(logo, BorderLayout.WEST);
        JPanel dir = painel(new GridBagLayout());
        dir.add(btnEntrar);
        dir.add(btnSair);
        btnSair.setVisible(false);
        btnEntrar.ao(() -> irParaAuth(true));
        btnSair.ao(this::sair);
        topo.add(dir, BorderLayout.EAST);
        return topo;
    }

    Coluna criarLanding() {
        Coluna c = new Coluna(0).pad(0, 20, 0, 20);
        // hero
        planeta = new Planeta();
        JLabel eyebrow = new JLabel("ALUNOS DA UNA EM ÓRBITA");
        Map<TextAttribute, Object> tr = new HashMap<>();
        tr.put(TextAttribute.TRACKING, 0.2f);
        eyebrow.setFont(F(Font.BOLD, 13.5f).deriveFont(tr));
        eyebrow.setForeground(ANEL);
        Texto pHero = new Texto("O NetUni conecta alunos da UNA: quem sabe fazer oferece o serviço, quem precisa publica o pedido. Filtre os anúncios por comunidade e combine tudo pelo chat. O pagamento é combinado entre vocês, fora do app.", F(Font.PLAIN, 18), CINZA);
        JPanel acoes = fluxo(12, 12, new Btn("Criar conta", Btn.E.PRIM, 2).ao(() -> irParaAuth(false)), new Btn("Já tenho conta", Btn.E.SEC, 2).ao(() -> irParaAuth(true)));
        c.por(margem(planeta, 40, 0, 24, 0), margem(eyebrow, 0, 0, 6, 0),
                margem(new TituloGradiente("Seu colega pode ser", "quem resolve", "o que você precisa.", FT(32)), 0, 0, 10, 0),
                pHero, margem(acoes, 26, 0, 56, 0));

        // cards
        c.add(margem(h2("Tudo da sua faculdade num lugar só"), 0, 0, 10, 0));
        Coluna grade = new Coluna(16);
        grade.por(cardLanding(VERDE, selo("PEDIDO"), "Preciso de ajuda", "Publique o que você precisa, como reforço de cálculo, ajuda com um trabalho ou um design, e espere um colega se oferecer."),
                cardLanding(CIANO, selo("OFERTA"), "Posso ajudar", "Anuncie sua habilidade e o preço que combina com você. Cada serviço concluído vira item do seu portfólio."),
                cardLanding(ROSA, null, "Comunidades", "Cada anúncio pode ter a etiqueta de uma comunidade, como Dev UNA ou Cálculo sem Medo. Use a aba Comunidades como filtro."),
                cardLanding(null, null, "Chat e reputação", "Combine tudo pelo chat. Depois de concluído, o contratante avalia de 1 a 5 e a média aparece no perfil."));
        c.add(margem(grade, 0, 0, 44, 0));

        // como funciona
        c.add(margem(h2("Como funciona"), 0, 0, 10, 0));
        String[][] passos = {
                {"Publique ou procure.", " Use a busca por tipo e texto, ou filtre pela comunidade."},
                {"Solicite.", " O autor do serviço aceita e vocês combinam valor e forma de pagamento pelo chat."},
                {"Execute e conclua.", " O prestador inicia, o contratante confirma a conclusão."},
                {"Avalie.", " A nota fica no perfil e o serviço entra no portfólio."}};
        Coluna lista = new Coluna(12);
        for (int i = 0; i < passos.length; i++) {
            final int n = i + 1;
            Caixa item = new Caixa(new ColunaLayout(0), PAINEL, LINHA, 14) {
                @Override protected void paintComponent(Graphics g) {
                    super.paintComponent(g);
                    Graphics2D g2 = aa(g);
                    for (int k = 3; k > 0; k--) { g2.setColor(new Color(25, 184, 255, 22)); g2.fill(new Ellipse2D.Float(14 - k * 2, 12 - k * 2, 30 + k * 4, 30 + k * 4)); }
                    g2.setPaint(gradiente135(30, 30, new float[]{0, 1}, new Color[]{AZUL, CIANO}));
                    g2.translate(14, 12);
                    g2.fill(new Ellipse2D.Float(0, 0, 30, 30));
                    g2.setColor(Color.WHITE);
                    g2.setFont(F(Font.BOLD, 15));
                    FontMetrics fm = g2.getFontMetrics();
                    String s = String.valueOf(n);
                    g2.drawString(s, (30 - fm.stringWidth(s)) / 2f, (30 - fm.getHeight()) / 2f + fm.getAscent());
                    g2.dispose();
                }
            };
            item.pad(14, 60, 14, 16).por(rico().t(passos[i][0], TEXTO, true, 16).t(passos[i][1], CINZA, false, 16));
            lista.add(item);
        }
        c.add(lista);
        c.add(margem(caixaAviso(rico().t("Sobre pagamento:", TEXTO, true, 16).t(" o NetUni só registra o valor e a forma combinados. Não existe carteira, checkout nem comissão dentro do app.", TEXTO, false, 16)), 18, 0, 44, 0));

        // rodape
        Coluna rodape = new Coluna(0).pad(32, 0, 48, 0) ;
        rodape.add(new Texto("Este app desktop segue a versão web no celular. O aplicativo mobile (Flutter) é o app principal e usa a mesma API.\nProjeto A3 · Ciência da Computação · UNA", F(Font.PLAIN, 14.5f), CINZA));
        JPanel envRodape = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) { g.setColor(LINHA); g.fillRect(0, 0, getWidth(), 1); }
        };
        envRodape.setOpaque(false);
        envRodape.add(rodape);
        c.add(envRodape);
        return c;
    }
    Caixa cardLanding(Color topo, Selo s, String titulo, String texto) {
        Caixa c = card(topo);
        if (s != null) c.add(s);
        c.add(margem(h3(titulo), s != null ? 8 : 0, 0, 6, 0));
        c.add(p(texto));
        return c;
    }

    Coluna criarAuth() {
        Coluna pg = new Coluna(0).pad(40, 20, 40, 20);
        Caixa caixa = new Caixa(new ColunaLayout(0), PAINEL, LINHA, 20).pad(26, 26, 26, 26);
        JComponent marca = new JComponent() {
            @Override public Dimension getPreferredSize() { return new Dimension(90, 86); }
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = aa(g);
                float x = (getWidth() - 72) / 2f;
                g2.setPaint(new RadialGradientPaint(new Point2D.Float(getWidth() / 2f, 36), 50, new float[]{0, 1}, new Color[]{new Color(25, 184, 255, 70), new Color(25, 184, 255, 0)}));
                g2.fillRect(0, 0, getWidth(), getHeight());
                desenharLogo(g2, x, 0, 72);
                g2.dispose();
            }
        };
        marca.putClientProperty("natural", "centro");
        caixa.add(marca);
        abasAuth = new Abas().aba("Entrar", null, () -> trocarAuth(true)).aba("Criar conta", null, () -> trocarAuth(false));
        caixa.add(margem(abasAuth, 0, 0, 6, 0));

        // login (RF02)
        lEmail = new Campo("");
        lSenha = new Senha();
        erroLogin = erroTexto();
        btnLogin = new Btn("Entrar", Btn.E.PRIM, 1).cheio().ao(this::enviarLogin);
        lEmail.addActionListener(e -> enviarLogin());
        lSenha.addActionListener(e -> enviarLogin());
        Btn demo = new Btn("usar ana@una.br / 123456", Btn.E.LINK, 0).ao(() -> { lEmail.setText("ana@una.br"); lSenha.setText("123456"); });
        JLabel paraTestar = rotuloSimples("Para testar: ", F(Font.PLAIN, 14.5f), CINZA);
        formLogin = new Coluna(0).por(rotulo("E-mail"), lEmail, rotulo("Senha"), lSenha,
                margem(fluxo(0, 2, paraTestar, demo), 10, 0, 0, 0), erroLogin, margem(btnLogin, 10, 0, 0, 0));

        // cadastro (RF01)
        cNome = limitar(new Campo(""), 100);
        cEmail = limitar(new Campo(""), 120);
        cSenha = limitar(new Senha(), 60);
        cCurso = limitar(new Campo(""), 100);
        cSemestre = limitar(new Campo(""), 2);
        erroCadastro = erroTexto();
        btnCadastro = new Btn("Criar conta", Btn.E.PRIM, 1).cheio().ao(this::enviarCadastro);
        formCadastro = new Coluna(0).por(rotulo("Nome"), cNome, rotulo("E-mail"), cEmail, rotulo("Senha (6 a 60 caracteres)"), cSenha,
                duasColunas(campo("Curso", cCurso), campo("Semestre", cSemestre)), erroCadastro, margem(btnCadastro, 10, 0, 0, 0));
        formCadastro.setVisible(false);
        caixa.por(formLogin, formCadastro);

        statusApi = new Texto("", F(Font.BOLD, 14.5f), CINZA);
        statusApi.setBorder(new EmptyBorder(16, 0, 0, 0));
        apiAtual = rotuloSimples(api, F(Font.PLAIN, 14.5f), CINZA);
        Btn trocar = new Btn("trocar", Btn.E.LINK, 0).ao(this::trocarApi);
        caixa.add(statusApi);
        caixa.add(margem(fluxo(0, 2, rotuloSimples("API: ", F(Font.PLAIN, 14.5f), CINZA), apiAtual, rotuloSimples(" · ", F(Font.PLAIN, 14.5f), CINZA), trocar), 6, 0, 0, 0));
        pg.add(caixa);
        return pg;
    }

    JPanel criarNav() {
        JPanel n = new JPanel(new GridLayout(1, 4)) {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(new Color(4, 10, 36, 248)); g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(LINHA); g.fillRect(0, 0, getWidth(), 1);
            }
        };
        n.setPreferredSize(new Dimension(390, 64));
        n.setBorder(new EmptyBorder(0, 4, 0, 4));
        String[][] itens = {{"explorar", "Anúncios"}, {"comunidades", "Comunidades"}, {"chat", "Chat"}, {"perfil", "Perfil"}};
        for (String[] i : itens) { ItemNav it = new ItemNav(i[0], i[1]); itensNav.put(i[0], it); n.add(it); }
        return n;
    }

    void mostrar(String id) {
        visivel = id;
        cartoes.show(telas, id);
        if ("landing".equals(id)) rolarTopo(landingScroll);
        if ("auth".equals(id)) rolarTopo(authScroll);
        revalidate(); repaint();
    }

    int abrirModal(Component c, boolean estreita) { modal.mostrar(c, estreita); return ++geracaoModal; }
    int abrirModal(Component c) { return abrirModal(c, false); }
    void fecharModal() {
        geracaoModal++;
        modal.setVisible(false);
        modal.corpo.removeAll();
        if ("chat".equals(tela)) carregarConversas(true);
    }
    void aviso(String texto) {
        toast.txt = texto;
        toast.setVisible(true);
        doLayout();
        toast.repaint();
        if (toast.some != null) toast.some.stop();
        toast.some = new Timer(2200, e -> toast.setVisible(false));
        toast.some.setRepeats(false);
        toast.some.start();
    }

    // ================================================================ autenticacao (RF01, RF02)
    void irParaAuth(boolean login) {
        trocarAuth(login);
        mostrar("auth");
        apiAtual.setText(api);
        if (apiOnline) mostrarStatus("ok", "● Servidor online");
    }
    void trocarAuth(boolean login) {
        formLogin.setVisible(login);
        formCadastro.setVisible(!login);
        abasAuth.ativar(login ? 0 : 1);
        formLogin.getParent().revalidate();
        formLogin.getParent().repaint();
    }
    void trocarApi() {
        String novo = (String) JOptionPane.showInputDialog(this, "Endereço da API (ex.: http://localhost:8080):", "NetUni", JOptionPane.PLAIN_MESSAGE, null, null, api);
        if (novo != null && !novo.isBlank()) {
            api = novo.trim().replaceAll("/+$", "");
            gravar("netuni_api", api);
            apiAtual.setText(api);
            apiOnline = false;
            acordarApi();
        }
    }
    void enviarLogin() {
        if (!btnLogin.isEnabled()) return;
        erroLogin.setText("");
        String email = lEmail.getText().trim(), senha = new String(lSenha.getPassword());
        if (email.isEmpty() || senha.isEmpty()) { erroLogin.setText("Preencha e-mail e senha."); return; }
        Runnable parar = esperando(btnLogin, "Entrando...");
        async(() -> chamar("POST", "/login", mapa("email", email, "senha", senha)),
                r -> { parar.run(); entrar(r); },
                e -> { parar.run(); erroLogin.setText(msg(e)); revalidate(); });
    }
    void enviarCadastro() {
        if (!btnCadastro.isEnabled()) return;
        erroCadastro.setText("");
        String nome = cNome.getText().trim(), email = cEmail.getText().trim(), senha = new String(cSenha.getPassword());
        String sem = cSemestre.getText().trim();
        if (nome.isEmpty() || email.isEmpty()) { erroCadastro.setText("Preencha nome e e-mail."); return; }
        if (senha.length() < 6) { erroCadastro.setText("A senha precisa ter de 6 a 60 caracteres."); return; }
        Integer semestre = null;
        if (!sem.isEmpty()) {
            try { semestre = Integer.parseInt(sem); } catch (NumberFormatException e) { semestre = -1; }
            if (semestre < 1 || semestre > 12) { erroCadastro.setText("O semestre vai de 1 a 12."); return; }
        }
        Object corpo = mapa("nome", nome, "email", email, "senha", senha, "curso", cCurso.getText().trim().isEmpty() ? null : cCurso.getText().trim(), "semestre", semestre);
        Runnable parar = esperando(btnCadastro, "Criando conta...");
        async(() -> { chamar("POST", "/usuarios", corpo); return chamar("POST", "/login", mapa("email", email, "senha", senha)); },
                r -> { parar.run(); entrar(r); },
                e -> { parar.run(); erroCadastro.setText(msg(e)); revalidate(); });
    }

    /** Botao "carregando": se demorar, explica que o servidor gratuito esta acordando. */
    Runnable esperando(Btn btn, String texto) {
        String original = btn.getText();
        btn.setEnabled(false);
        btn.setText(texto);
        Timer t1 = new Timer(3000, e -> { if (!apiOnline) mostrarStatus("acordando", "O servidor gratuito está acordando. Isso leva até 1 minuto, não feche o app..."); });
        Timer t2 = new Timer(20000, e -> btn.setText("Ainda conectando..."));
        t1.setRepeats(false); t2.setRepeats(false); t1.start(); t2.start();
        return () -> { t1.stop(); t2.stop(); btn.setEnabled(true); btn.setText(original); };
    }
    void mostrarStatus(String tipoStatus, String texto) {
        statusApi.setText(texto);
        statusApi.revalidate();
        statusApi.setForeground(switch (tipoStatus) { case "ok" -> VERDE; case "acordando" -> AMARELO; case "fora" -> ERRO; default -> CINZA; });
    }
    /** Assim que o app abre, "cutuca" o servidor para ele ir acordando. */
    void acordarApi() {
        mostrarStatus("acordando", "Conectando ao servidor...");
        Timer t = new Timer(3000, e -> { if (!apiOnline) mostrarStatus("acordando", "O servidor gratuito está acordando. Isso leva até 1 minuto..."); });
        t.setRepeats(false);
        t.start();
        String alvo = api;
        async(() -> http.send(HttpRequest.newBuilder(URI.create(alvo + "/servicos")).timeout(Duration.ofSeconds(90)).GET().build(), HttpResponse.BodyHandlers.discarding()),
                r -> { t.stop(); apiOnline = true; mostrarStatus("ok", "● Servidor online"); },   // qualquer resposta (mesmo 401) = servidor de pe
                e -> { t.stop(); mostrarStatus("fora", "● Não consegui falar com o servidor. Confira se a API está no ar no painel do Render."); });
    }

    void entrar(Object resp) {
        token = S(resp, "token");
        usuario = M(resp, "usuario");
        gravar("netuni_token", token);
        btnEntrar.setVisible(false);
        btnSair.setVisible(true);
        mostrar("app");
        ir("explorar");
    }
    void sair() {
        pararTudo();
        token = null; usuario = null; tela = null; conversaAberta = null; comunidadeAberta = null;
        gravar("netuni_token", null);
        btnEntrar.setVisible(true);
        btnSair.setVisible(false);
        fecharModal();
        mostrar("landing");
    }

    // ================================================================ navegacao
    void pararTudo() { if (timerChat != null) { timerChat.stop(); timerChat = null; } }
    void ir(String t) {
        pararTudo();
        tela = t;
        geracao++;
        for (ItemNav it : itensNav.values()) { it.ativo = it.id.equals(t) || ("contratacoes".equals(t) && "chat".equals(it.id)); it.repaint(); }
        listaServicos = null; listaConversas = null; mensagens = null;
        switch (t) {
            case "comunidades" -> telaComunidades();
            case "chat" -> telaChat();
            case "contratacoes" -> telaContratacoes();
            case "perfil" -> telaPerfil();
            default -> telaExplorar();
        }
    }
    void definirConteudo(Component c) {
        areaConteudo.removeAll();
        areaConteudo.add(c, BorderLayout.CENTER);
        areaConteudo.revalidate();
        areaConteudo.repaint();
    }
    Coluna novaPagina() {
        Coluna c = new Coluna(0).pad(24, 20, 60, 20);
        definirConteudo(rolavel(c));
        return c;
    }
    static void trocar(Container alvo, Component... novos) {
        alvo.removeAll();
        for (Component c : novos) if (c != null) alvo.add(c);
        alvo.revalidate();
        alvo.repaint();
    }

    List<Object> carregarComunidades() throws Exception { return LS(chamar("GET", "/comunidades", null)); }

    // ================================================================ COMUNIDADES (RF13): funcionam como filtro
    // O anunciante escolhe a comunidade (etiqueta) ao publicar. Aqui a aba mostra so os anuncios
    // daquela comunidade, e eles continuam aparecendo na lista geral de Anuncios.
    void telaComunidades() {
        if (comunidadeAberta != null) { telaUmaComunidade(comunidadeAberta); return; }
        Coluna pg = novaPagina();
        pg.add(tituloTela("Comunidades", new Btn("+ Criar comunidade", Btn.E.PRIM, 1).ao(this::formNovaComunidade)));
        pg.add(margem(meta("Cada anúncio pode ter a etiqueta de uma comunidade. Escolha uma para ver só os anúncios dela."), 0, 0, 16, 0));
        Campo buscaCom = new Campo("Buscar comunidade");
        pg.add(margem(buscaCom, 0, 0, 16, 0));
        Coluna lista = new Coluna(16).pad(0, 0, 30, 0);
        lista.add(vazio("Carregando..."));
        pg.add(lista);
        int g = geracao;
        async(this::carregarComunidades, todas -> {
            if (g != geracao) return;
            comunidades = todas;
            Runnable desenhar = () -> {
                String termo = buscaCom.getText().trim().toLowerCase();
                lista.removeAll();
                for (Object c : todas) {
                    if (termo.isEmpty() || (S(c, "nome") + " " + nz(S(c, "descricao"), "")).toLowerCase().contains(termo)) lista.add(cardComunidade(c));
                }
                if (lista.getComponentCount() == 0) lista.add(vazio("Nenhuma comunidade encontrada. Que tal criar a primeira?"));
                lista.revalidate(); lista.repaint();
            };
            aoMudar(buscaCom, desenhar);
            desenhar.run();
        }, e -> { if (g == geracao) trocar(lista, new TextoCentro(semRecursoNovo(e), F(Font.BOLD, 16), ERRO, 36, 16)); });
    }

    /** Banner colorido da comunidade com o icone por cima (.com-banner + .com-icone). */
    static class CabecaCom extends JComponent {
        final Color cor; final String icone; final int altBanner;
        CabecaCom(Color cor, String icone, int altBanner) { this.cor = cor; this.icone = icone; this.altBanner = altBanner; }
        @Override public Dimension getPreferredSize() { return new Dimension(300, altBanner + 26); }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = aa(g);
            int w = getWidth();
            Area banner = new Area(new RoundRectangle2D.Float(0, 0, w, altBanner + 40, 40, 40));
            banner.intersect(new Area(new Rectangle(0, 0, w, altBanner)));
            g2.setPaint(gradiente135(w, altBanner, new float[]{0, .9f, 1}, new Color[]{cor, ESPACO, ESPACO}));
            g2.fill(banner);
            g2.setPaint(new RadialGradientPaint(new Point2D.Float(w * .8f, altBanner * .2f), Math.max(1, w * .4f), new float[]{0, 1}, new Color[]{new Color(255, 255, 255, 64), new Color(255, 255, 255, 0)}));
            g2.fill(banner);
            Shape caixa = new RoundRectangle2D.Float(17.5f, altBanner - 30.5f, 55, 55, 34, 34);
            g2.setColor(PAINEL_FORTE); g2.fill(caixa);
            g2.setColor(cor); g2.setStroke(new BasicStroke(3)); g2.draw(caixa);
            g2.setFont(new Font("Dialog", Font.PLAIN, 28));
            FontMetrics fm = g2.getFontMetrics();
            String ic = icone == null || icone.isEmpty() ? "🪐" : icone;
            g2.setColor(Color.WHITE);
            g2.drawString(ic, 16 + (58 - fm.stringWidth(ic)) / 2f, altBanner - 32 + (58 - fm.getHeight()) / 2f + fm.getAscent());
            g2.dispose();
        }
    }

    Component cardComunidade(Object c) {
        Color cor = corOu(S(c, "cor"), AZUL);
        Caixa card = new Caixa(new ColunaLayout(0), PAINEL, LINHA, 20);
        Coluna corpo = new Coluna(4).pad(8, 16, 16, 16);
        corpo.por(h3(S(c, "nome")), new Texto(nz(S(c, "descricao"), ""), F(Font.PLAIN, 15), CINZA),
                margem(new Btn("Ver anúncios (" + Math.max(0, L(c, "anuncios")) + ")", Btn.E.PRIM, 0), 8, 0, 0, 0));
        card.por(new CabecaCom(cor, S(c, "icone"), 84), corpo);
        clicavel(card, () -> abrirComunidade(M(c)));
        return card;
    }
    void abrirComunidade(Map<String, Object> c) {
        if (c == null) return;
        if (modal.isVisible()) fecharModal();
        comunidadeAberta = c;
        ir("comunidades");
    }
    void telaUmaComunidade(Map<String, Object> c) {
        Coluna pg = novaPagina();
        Color cor = corOu(S(c, "cor"), AZUL);
        Caixa topo = new Caixa(new ColunaLayout(0), PAINEL, LINHA, 20);
        Coluna corpo = new Coluna(0).pad(10, 18, 18, 18);
        corpo.por(h2(S(c, "nome")), margem(meta(nz(S(c, "descricao"), "")), 4, 0, 12, 0),
                fluxo(new Btn("← Todas", Btn.E.SEC, 0).ao(() -> { comunidadeAberta = null; ir("comunidades"); }),
                        new Btn("+ Anunciar aqui", Btn.E.PRIM, 0).ao(() -> formPublicar(L(c, "id")))));
        topo.por(new CabecaCom(cor, S(c, "icone"), 110), corpo);
        pg.add(margem(topo, 0, 0, 18, 0));
        listaServicos = new Coluna(12);
        listaServicos.add(vazio("Carregando..."));
        pg.add(listaServicos);
        carregarServicos();
    }

    static final String[] EMOJIS = {"🪐", "💻", "📐", "🎨", "🚀", "☕", "📚", "🧪", "🎮", "⚽", "🎵", "🌱"};
    void formNovaComunidade() {
        String[] icone = {EMOJIS[0]};
        Color[] cor = {AZUL};
        Campo nome = limitar(new Campo("Ex.: Estrutura de Dados 2026"), 60);
        AreaTexto desc = limitar(new AreaTexto("Que tipo de anúncio entra aqui?"), 300);
        JPanel emojis = fluxo(6, 6);
        List<JComponent> botoes = new ArrayList<>();
        for (String e : EMOJIS) {
            JComponent b = new JComponent() {
                @Override public Dimension getPreferredSize() { return new Dimension(42, 42); }
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = aa(g);
                    boolean ativo = icone[0].equals(e);
                    Shape r = new RoundRectangle2D.Float(1.5f, 1.5f, 39, 39, 22, 22);
                    g2.setColor(CAMPO); g2.fill(r);
                    if (ativo) { g2.setColor(new Color(25, 184, 255, 64)); g2.setStroke(new BasicStroke(3)); g2.draw(r); }
                    g2.setStroke(new BasicStroke(1));
                    g2.setColor(ativo ? CIANO : LINHA); g2.draw(r);
                    g2.setFont(new Font("Dialog", Font.PLAIN, 21));
                    FontMetrics fm = g2.getFontMetrics();
                    g2.setColor(Color.WHITE);
                    g2.drawString(e, (42 - fm.stringWidth(e)) / 2f, (42 - fm.getHeight()) / 2f + fm.getAscent());
                    g2.dispose();
                }
            };
            clicavel(b, () -> { icone[0] = e; botoes.forEach(JComponent::repaint); });
            botoes.add(b);
            emojis.add(b);
        }
        JComponent amostra = new JComponent() {
            @Override public Dimension getPreferredSize() { return new Dimension(300, 44); }
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = aa(g);
                fundoCampo(g2, this);
                g2.setColor(cor[0]);
                g2.fill(new RoundRectangle2D.Float(6, 6, getWidth() - 12, getHeight() - 12, 12, 12));
                bordaCampo(g2, this, false);
                g2.dispose();
            }
        };
        clicavel(amostra, () -> { Color c = JColorChooser.showDialog(this, "Cor da comunidade", cor[0]); if (c != null) { cor[0] = c; amostra.repaint(); } });
        Texto erro = erroTexto();
        Btn criar = new Btn("Criar comunidade", Btn.E.PRIM, 1).cheio();
        criar.ao(() -> {
            erro.setText("");
            String hexCor = String.format("#%02x%02x%02x", cor[0].getRed(), cor[0].getGreen(), cor[0].getBlue());
            Object corpo = mapa("nome", nome.getText().trim(), "descricao", desc.getText().trim().isEmpty() ? null : desc.getText().trim(), "icone", icone[0], "cor", hexCor);
            criar.setEnabled(false);
            async(() -> chamar("POST", "/comunidades", corpo), c -> {
                comunidades = new ArrayList<>();
                aviso("Comunidade criada!");
                abrirComunidade(M(c));
            }, e -> { criar.setEnabled(true); erro.setText(semRecursoNovo(e)); modal.revalidate(); });
        });
        abrirModal(new Coluna(0).por(h2("Nova comunidade"), rotulo("Nome"), nome, rotulo("Descrição"), desc, rotulo("Ícone"), emojis,
                rotulo("Cor"), amostra, erro, margem(criar, 10, 0, 0, 0)));
    }

    // ================================================================ SERVICOS (RF06, RF07, RF04)
    void telaExplorar() {
        Coluna pg = novaPagina();
        String[][] ops = {{"", "Todos"}, {"PEDIDO", "Pedidos"}, {"OFERTA", "Ofertas"}};
        Color[] cores = {null, VERDE, CIANO};
        Abas abas = new Abas();
        for (int i = 0; i < ops.length; i++) {
            String v = ops[i][0];
            abas.aba(ops[i][1], cores[i], () -> { tipo = v; carregarServicos(); });
            if (v.equals(tipo)) abas.ativar(i);
        }
        Campo campoBusca = new Campo("Buscar por título ou descrição");
        campoBusca.setText(busca);
        Timer espera = new Timer(350, e -> carregarServicos());
        espera.setRepeats(false);
        aoMudar(campoBusca, () -> { busca = campoBusca.getText(); espera.restart(); });
        Btn publicar = new Btn("+ Publicar anúncio", Btn.E.PRIM, 1).ao(() -> formPublicar(null));
        pg.add(margem(new Coluna(10).por(abas, campoBusca, publicar), 0, 0, 16, 0));
        listaServicos = new Coluna(12);
        listaServicos.add(vazio("Carregando..."));
        pg.add(listaServicos);
        carregarServicos();
    }

    void carregarServicos() {
        Coluna alvo = listaServicos;
        if (alvo == null) return;
        List<String> q = new ArrayList<>();
        if (!tipo.isEmpty()) q.add("tipo=" + tipo);
        if (!busca.trim().isEmpty()) q.add("busca=" + enc(busca.trim()));
        boolean naComunidade = "comunidades".equals(tela) && comunidadeAberta != null;
        if (naComunidade) q.add("comunidadeId=" + L(comunidadeAberta, "id"));
        String caminho = "/servicos" + (q.isEmpty() ? "" : "?" + String.join("&", q));
        int seq = ++seqServicos;
        async(() -> LS(chamar("GET", caminho, null)), lista -> {
            if (alvo != listaServicos || seq != seqServicos) return;
            alvo.removeAll();
            if (lista.isEmpty()) alvo.add(vazio(naComunidade ? "Ainda não há anúncios nesta comunidade." : "Nenhum serviço encontrado."));
            for (Object s : lista) alvo.add(cardServico(s));
            alvo.revalidate(); alvo.repaint();
        }, e -> { if (alvo == listaServicos && seq == seqServicos) trocar(alvo, falha(e)); });
    }

    /** Etiqueta da comunidade no anuncio (clicavel: abre o filtro da comunidade). */
    Selo tagComunidade(Map<String, Object> c) {
        if (c == null) return null;
        Color cor = corOu(S(c, "cor"), AZUL);
        Selo s = new Selo(nz(S(c, "icone"), "🪐") + " " + S(c, "nome"), alfa(cor, 89), Color.WHITE, alfa(cor, 179));
        s.putClientProperty("clique", true);
        s.setToolTipText("Ver anúncios desta comunidade");
        s.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        s.addMouseListener(new MouseAdapter() { @Override public void mouseClicked(MouseEvent e) { abrirComunidade(c); } });
        return s;
    }

    Rico metaServico(Object s, boolean detalhe) {
        Rico r = rico();
        if (detalhe) r.t("Por ", CINZA, false).t(S(s, "autor", "nome"), TEXTO, true).t(" (" + nz(S(s, "autor", "curso"), "UNA") + ") · ", CINZA, false);
        else r.t(S(s, "autor", "nome") + " · " + nz(S(s, "autor", "curso"), "UNA") + " · ", CINZA, false);
        r.t(valorAnuncio(s), TEXTO, true);
        long prazo = L(s, "prazoDias");
        if (prazo > 0) r.t((detalhe ? " · prazo " : " · ") + prazo + " dia(s)", CINZA, false);
        if (detalhe) r.t(" · " + S(s, "status"), CINZA, false);
        return r;
    }

    Component cardServico(Object s) {
        String d = nz(S(s, "descricao"), "");
        Caixa card = card("PEDIDO".equals(S(s, "tipo")) ? VERDE : CIANO);
        card.por(fluxo(6, 6, selo(S(s, "tipo")), tagComunidade(M(s, "comunidade"))),
                margem(h3(S(s, "titulo")), 8, 0, 6, 0),
                margem(p(d.length() > 140 ? d.substring(0, 140) + "..." : d), 0, 0, 8, 0),
                metaServico(s, false));
        clicavel(card, () -> detalheServico(L(s, "id")));
        return card;
    }

    void detalheServico(long id) {
        int g = abrirModal(vazio("Carregando..."));
        async(() -> chamar("GET", "/servicos/" + id, null), s -> {
            if (g != geracaoModal) return;
            boolean meu = L(s, "autor", "id") == meuId();
            boolean encerrado = "ENCERRADO".equals(S(s, "status"));
            String papel = "OFERTA".equals(S(s, "tipo")) ? "contratar este serviço" : "me oferecer para este pedido";
            Coluna c = new Coluna(0);
            c.por(fluxo(6, 6, selo(S(s, "tipo")), tagComunidade(M(s, "comunidade"))),
                    margem(h2(S(s, "titulo")), 8, 0, 8, 0),
                    margem(p(S(s, "descricao")), 0, 0, 12, 0),
                    margem(metaServico(s, true), 0, 0, 10, 0),
                    margem(new Btn("Ver perfil do autor", Btn.E.LINK, 0).ao(() -> verPerfilDe(L(s, "autor", "id"))), 0, 0, 14, 0));
            if (meu) {
                c.add(caixaAviso(rico().t("Este serviço é seu.", TEXTO, false, 16)));
                if (!encerrado) {
                    Btn enc = new Btn("Encerrar serviço", Btn.E.PERIGO, 1);
                    enc.ao(() -> async(() -> chamar("DELETE", "/servicos/" + id, null), r -> {
                        fecharModal();
                        if ("perfil".equals(tela)) telaPerfil(); else carregarServicos();
                    }, e -> aviso(msg(e))));
                    c.add(margem(enc, 14, 0, 0, 0));
                }
            } else if (encerrado) {
                c.add(caixaAviso(rico().t("Serviço encerrado.", TEXTO, false, 16)));
            } else {
                AreaTexto obs = limitar(new AreaTexto(""), 500);
                Texto erro = erroTexto();
                Btn sol = new Btn("Quero " + papel, Btn.E.PRIM, 1);
                sol.ao(() -> {
                    sol.setEnabled(false);
                    erro.setText("");
                    String o = obs.getText().trim();
                    async(() -> chamar("POST", "/contratacoes", mapa("servicoId", id, "observacoes", o.isEmpty() ? null : o)), r -> {
                        fecharModal();
                        conversaAberta = L(r, "id");
                        ir("chat");
                    }, e -> { erro.setText(msg(e)); sol.setEnabled(true); modal.revalidate(); });
                });
                c.por(rotulo("Observações para " + S(s, "autor", "nome") + " (opcional)"), obs, erro, margem(sol, 10, 0, 0, 0));
            }
            abrirModal(c);
        }, e -> { if (g == geracaoModal) abrirModal(falha(e)); });
    }

    void formPublicar(Long comunidadeId) {
        if (comunidades.isEmpty()) {
            async(this::carregarComunidades, r -> { comunidades = r; montarFormPublicar(comunidadeId); }, e -> montarFormPublicar(comunidadeId));
        } else montarFormPublicar(comunidadeId);
    }
    void montarFormPublicar(Long comunidadeId) {
        Escolha tipoSel = new Escolha().op("OFERTA", "OFERTA - eu posso fazer").op("PEDIDO", "PEDIDO - eu preciso");
        Campo titulo = limitar(new Campo(""), 120);
        AreaTexto desc = limitar(new AreaTexto(""), 2000);
        Escolha modalidade = new Escolha().op("VALOR", "R$ - valor definido").op("A_COMBINAR", "A combinar com o anunciante").op("TROCA", "Troca de serviço");
        Campo prazo = limitar(new Campo(""), 3);
        Campo preco = limitar(new Campo(""), 12);
        Campo troca = limitar(new Campo("Ex.: aula de inglês, revisão de texto..."), 200);
        Coluna campoPreco = campo("Preço (R$)", preco);
        Coluna campoTroca = campo("O que você aceita em troca?", troca);
        campoTroca.setVisible(false);
        // Menu "Forma de pagamento": mostra so o campo que faz sentido para a opcao escolhida.
        Map<String, String> dicas = Map.of(
                "VALOR", "Você informa o valor agora (pode ser negociado depois).",
                "A_COMBINAR", "Sem preço no anúncio: o valor é combinado na conversa.",
                "TROCA", "Sem dinheiro: vocês trocam um serviço por outro.");
        Texto dica = meta(dicas.get("VALOR"));
        Escolha com = new Escolha().op("", "Sem comunidade");
        for (Object c : comunidades) com.op(String.valueOf(L(c, "id")), nz(S(c, "icone"), "") + " " + S(c, "nome"));
        if (comunidadeId != null) com.selecionar(String.valueOf(comunidadeId));
        Texto erro = erroTexto();
        Btn publicar = new Btn("Publicar", Btn.E.PRIM, 1).cheio();
        modalidade.addActionListener(e -> {
            String m = modalidade.valor();
            campoPreco.setVisible("VALOR".equals(m));
            campoTroca.setVisible("TROCA".equals(m));
            dica.setText(dicas.get(m));
            modal.revalidate(); modal.repaint();
        });
        publicar.ao(() -> {
            erro.setText("");
            String m = modalidade.valor();
            String t = titulo.getText().trim(), d = desc.getText().trim();
            if (t.isEmpty() || d.isEmpty()) { erro.setText("Preencha o título e a descrição."); modal.revalidate(); return; }
            Integer dias;
            try { dias = Integer.parseInt(prazo.getText().trim()); } catch (NumberFormatException ex) { dias = null; }
            if (dias == null || dias < 1 || dias > 365) { erro.setText("O prazo deve ser de 1 a 365 dias."); modal.revalidate(); return; }
            Double valor = null;
            if ("VALOR".equals(m)) {
                try { valor = Double.parseDouble(preco.getText().trim().replace(",", ".")); } catch (NumberFormatException ex) { valor = null; }
                if (valor == null || valor < 0) { erro.setText("Informe um preço válido (R$)."); modal.revalidate(); return; }
            }
            if ("TROCA".equals(m) && troca.getText().trim().isEmpty()) { erro.setText("Diga o que você aceita em troca."); modal.revalidate(); return; }
            String comId = com.valor();
            Object corpo = mapa("tipo", tipoSel.valor(), "titulo", t, "descricao", d, "modalidade", m,
                    "preco", valor, "troca", "TROCA".equals(m) ? troca.getText().trim() : null, "prazoDias", dias,
                    "comunidadeId", comId == null || comId.isEmpty() ? null : Long.parseLong(comId));
            publicar.setEnabled(false);
            async(() -> chamar("POST", "/servicos", corpo), r -> {
                fecharModal();
                aviso("Anúncio publicado!");
                if ("perfil".equals(tela)) telaPerfil(); else carregarServicos();
            }, e -> { publicar.setEnabled(true); erro.setText(msg(e)); modal.revalidate(); });
        });
        abrirModal(new Coluna(0).por(h2("Publicar anúncio"),
                rotulo("Tipo"), tipoSel,
                rotulo("Título"), titulo,
                rotulo("Descrição"), desc,
                duasColunas(campo("Forma de pagamento", modalidade), campo("Prazo (dias)", prazo)),
                campoPreco, campoTroca,
                margem(dica, 6, 0, 0, 0),
                rotulo("Comunidade (etiqueta, opcional)"), com,
                margem(meta("O anúncio aparece na lista geral e também na aba da comunidade."), 6, 0, 0, 0),
                erro, margem(publicar, 10, 0, 0, 0)));
    }

    // ================================================================ CHAT (RF08)
    void telaChat() {
        chatLayout = new JPanel(new CardLayout()) {
            @Override protected void paintComponent(Graphics g) { g.setColor(PAINEL); g.fillRect(0, 0, getWidth(), getHeight()); }
        };
        chatLayout.setOpaque(false);
        Coluna lado = new Coluna(0);
        JLabel h = rotuloSimples("Conversas", F(Font.BOLD, 18.5f), TEXTO);
        h.setBorder(new EmptyBorder(16, 16, 6, 16));
        listaConversas = new Coluna(0);
        listaConversas.add(vazio("Carregando..."));
        lado.por(h, listaConversas);
        chatLayout.add(rolavel(lado), "lista");
        painelConversa = painel(new BorderLayout());
        chatLayout.add(painelConversa, "painel");
        definirConteudo(chatLayout);
        carregarConversas(false);
        if (conversaAberta != null) abrirConversa(conversaAberta);
    }

    void carregarConversas(boolean silencioso) {
        Coluna alvo = listaConversas;
        if (alvo == null) return;
        long eu = meuId();
        async(() -> {
            List<Object> cs = LS(chamar("GET", "/contratacoes", null));
            // busca a ultima mensagem de cada conversa para mostrar a previa
            List<Tarefa<Object>> ts = new ArrayList<>();
            for (Object c : cs) ts.add(() -> {
                try { List<Object> m = LS(chamar("GET", "/contratacoes/" + L(c, "id") + "/mensagens", null)); return m.isEmpty() ? null : m.get(m.size() - 1); }
                catch (Exception e) { return null; }
            });
            Object[] ultimas = todos(ts);
            List<Object[]> r = new ArrayList<>();
            for (int i = 0; i < cs.size(); i++) r.add(new Object[]{cs.get(i), ultimas[i]});
            r.sort(Comparator.comparing((Object[] x) -> Optional.ofNullable(data(x[1] != null ? at(x[1], "data") : at(x[0], "data"))).orElse(LocalDateTime.MIN)).reversed());
            return r;
        }, r -> {
            if (alvo != listaConversas) return;
            alvo.removeAll();
            if (r.isEmpty()) {
                alvo.add(vazio("Você ainda não tem conversas."));
                alvo.add(naturalC(new Btn("Ver serviços", Btn.E.PRIM, 0).ao(() -> ir("explorar")), "centro"));
            }
            for (Object[] x : r) alvo.add(itemConversa(x[0], x[1], eu));
            alvo.revalidate(); alvo.repaint();
        }, e -> { if (!silencioso && alvo == listaConversas) trocar(alvo, falha(e)); });
    }

    Component itemConversa(Object c, Object ultima, long eu) {
        Object outro = L(c, "contratante", "id") == eu ? at(c, "prestador") : at(c, "contratante");
        String previa = ultima != null ? (L(ultima, "remetenteId") == eu ? "Você: " : "") + S(ultima, "conteudo") : S(c, "servico", "titulo");
        long id = L(c, "id");
        JPanel item = new JPanel(new Linha(12)) {
            boolean sobre;
            {
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) { sobre = true; repaint(); }
                    @Override public void mouseExited(MouseEvent e) { sobre = getMousePosition(true) != null; repaint(); }
                });
            }
            @Override protected void paintComponent(Graphics g) {
                if (Objects.equals(conversaAberta, id)) { g.setColor(AZUL_CLARO); g.fillRect(0, 0, getWidth(), getHeight()); }
                else if (sobre) { g.setColor(new Color(255, 255, 255, 10)); g.fillRect(0, 0, getWidth(), getHeight()); }
                g.setColor(LINHA_FRACA); g.fillRect(0, getHeight() - 1, getWidth(), 1);
            }
        };
        item.setOpaque(false);
        item.setBorder(new EmptyBorder(12, 16, 12, 16));
        JPanel txt = painel(new GridLayout(3, 1, 0, 1));
        txt.add(rotuloSimples(S(outro, "nome"), F(Font.BOLD, 16), TEXTO));
        txt.add(rotuloSimples(previa, F(Font.PLAIN, 13.5f), CINZA));
        txt.add(rotuloSimples(S(c, "servico", "titulo") + " · " + nomeStatus(S(c, "status")), F(Font.PLAIN, 13.5f), CINZA));
        JLabel quando = rotuloSimples(ultima != null ? hora(at(ultima, "data")) : "", F(Font.PLAIN, 12), CINZA);
        quando.putClientProperty("alto", true);
        item.add(new Avatar(S(outro, "nome"), 44));
        item.add(flex(txt));
        item.add(quando);
        clicavel(item, () -> abrirConversa(id));
        return item;
    }

    void abrirConversa(long id) {
        conversaAberta = id;
        assinaturaMsgs = "";
        mensagens = null;
        pararTudo();
        ((CardLayout) chatLayout.getLayout()).show(chatLayout, "painel");
        trocar(painelConversa, vazio("Carregando..."));
        int g = geracao;
        long eu = meuId();
        async(() -> chamar("GET", "/contratacoes/" + id, null), c -> {
            if (g != geracao || !Objects.equals(conversaAberta, id)) return;
            Object outro = L(c, "contratante", "id") == eu ? at(c, "prestador") : at(c, "contratante");
            JComponent voltar = new JComponent() {
                @Override public Dimension getPreferredSize() { return new Dimension(32, 32); }
                @Override protected void paintComponent(Graphics gr) { Graphics2D g2 = aa(gr); icone(g2, "voltar", 4, 4, 24, TEXTO); g2.dispose(); }
            };
            clicavel(voltar, () -> {
                conversaAberta = null;
                pararTudo();
                ((CardLayout) chatLayout.getLayout()).show(chatLayout, "lista");
                carregarConversas(true);
            });
            JPanel txt = painel(new GridLayout(2, 1));
            txt.add(rotuloSimples(S(outro, "nome"), F(Font.BOLD, 16), TEXTO));
            txt.add(rotuloSimples(S(c, "servico", "titulo") + " · " + nomeStatus(S(c, "status")) + " · " + dinheiro(D(c, "valorNegociado")), F(Font.PLAIN, 13.5f), CINZA));
            JPanel topo = new JPanel(new Linha(12)) {
                @Override protected void paintComponent(Graphics gr) { gr.setColor(LINHA); gr.fillRect(0, getHeight() - 1, getWidth(), 1); }
            };
            topo.setOpaque(false);
            topo.setBorder(new EmptyBorder(12, 12, 12, 16));
            topo.add(voltar);
            topo.add(new Avatar(S(outro, "nome"), 44));
            topo.add(flex(txt));
            topo.add(new Btn("Detalhes", Btn.E.SEC, 0).ao(() -> detalheContratacao(id)));

            mensagens = new Coluna(6).pad(16, 16, 16, 16);
            mensagens.add(vazio("Carregando..."));
            spMensagens = rolavel(mensagens);

            Campo texto = limitar(new Campo("Mensagem"), 1000);
            Btn enviar = new Btn("Enviar", Btn.E.PRIM, 0);
            Runnable mandar = () -> {
                String t = texto.getText().trim();
                if (t.isEmpty()) return;
                texto.setText("");
                async(() -> chamar("POST", "/contratacoes/" + id + "/mensagens", mapa("conteudo", t)),
                        r -> { carregarMensagens(id, true); carregarConversas(true); },
                        e -> { aviso(msg(e)); texto.setText(t); });
            };
            enviar.ao(mandar);
            texto.addActionListener(e -> mandar.run());
            JPanel envio = new JPanel(new Linha(8)) {
                @Override protected void paintComponent(Graphics gr) { gr.setColor(LINHA); gr.fillRect(0, 0, getWidth(), 1); }
            };
            envio.setOpaque(false);
            envio.setBorder(new EmptyBorder(12, 12, 12, 12));
            envio.add(flex(texto));
            envio.add(enviar);

            painelConversa.removeAll();
            painelConversa.add(topo, BorderLayout.NORTH);
            painelConversa.add(spMensagens, BorderLayout.CENTER);
            painelConversa.add(envio, BorderLayout.SOUTH);
            painelConversa.revalidate();
            painelConversa.repaint();
            carregarMensagens(id, true);
            // "tempo real" simples: busca mensagens novas a cada 4 segundos
            timerChat = new Timer(4000, e -> { if ("chat".equals(tela) && Objects.equals(conversaAberta, id)) carregarMensagens(id, false); });
            timerChat.start();
            texto.requestFocusInWindow();
        }, e -> { if (g == geracao && Objects.equals(conversaAberta, id)) trocar(painelConversa, falha(e)); });
    }

    void carregarMensagens(long id, boolean rolarParaFim) {
        Coluna alvo = mensagens;
        JScrollPane sp = spMensagens;
        if (alvo == null) return;
        long eu = meuId();
        async(() -> LS(chamar("GET", "/contratacoes/" + id + "/mensagens", null)), msgs -> {
            if (!Objects.equals(conversaAberta, id) || alvo != mensagens) return;
            JScrollBar b = sp.getVerticalScrollBar();
            boolean perto = b.getMaximum() - b.getValue() - b.getVisibleAmount() < 80;
            String ass = msgs.size() + ":" + (msgs.isEmpty() ? 0 : L(msgs.get(msgs.size() - 1), "id"));
            if (ass.equals(assinaturaMsgs)) return;
            assinaturaMsgs = ass;
            alvo.removeAll();
            if (msgs.isEmpty()) alvo.add(vazio("Diga oi e combine os detalhes do serviço."));
            for (Object m : msgs) {
                if (at(m, "remetenteId") == null) { alvo.add(new Balao(S(m, "conteudo"), null, 2)); continue; }
                boolean meu = L(m, "remetenteId") == eu;
                alvo.add(new Balao(S(m, "conteudo"), (meu ? "" : S(m, "remetenteNome") + " · ") + hora(at(m, "data")), meu ? 1 : 0));
            }
            alvo.revalidate(); alvo.repaint();
            if (rolarParaFim || perto) rolarFim(sp);
        }, e -> { /* tenta de novo no proximo ciclo */ });
    }

    // ================================================================ CONTRATACOES (RF09, RF10, RF11)
    void telaContratacoes() {
        Coluna pg = novaPagina();
        pg.add(tituloTela("Minhas contratações", new Btn("Abrir chat", Btn.E.SEC, 0).ao(() -> ir("chat"))));
        Coluna lista = new Coluna(12);
        lista.add(vazio("Carregando..."));
        pg.add(lista);
        int g = geracao;
        long eu = meuId();
        async(() -> LS(chamar("GET", "/contratacoes", null)), cs -> {
            if (g != geracao) return;
            lista.removeAll();
            if (cs.isEmpty()) lista.add(vazio("Você ainda não tem contratações. Explore os serviços e solicite um."));
            for (Object c : cs) {
                boolean contratante = L(c, "contratante", "id") == eu;
                Object outro = contratante ? at(c, "prestador") : at(c, "contratante");
                Caixa card = card("PEDIDO".equals(S(c, "servico", "tipo")) ? VERDE : CIANO);
                card.por(fluxo(6, 6, seloStatus(S(c, "status")), selo(S(c, "servico", "tipo"))),
                        margem(h3(S(c, "servico", "titulo")), 8, 0, 4, 0),
                        meta("Você é " + (contratante ? "Contratante" : "Prestador") + " · com " + S(outro, "nome") + " · " + dataBR(at(c, "data"))));
                clicavel(card, () -> detalheContratacao(L(c, "id")));
                lista.add(card);
            }
            lista.revalidate(); lista.repaint();
        }, e -> { if (g == geracao) trocar(lista, falha(e)); });
    }

    static final Map<String, String> ROTULO_ACAO = Map.of("NEGOCIAR", "Registrar valor e pagamento", "ACEITAR", "Aceitar", "INICIAR", "Iniciar serviço",
            "CONCLUIR", "Confirmar conclusão", "AVALIAR", "Avaliar", "CANCELAR", "Cancelar");
    static final Map<String, String> STATUS_DA_ACAO = Map.of("ACEITAR", "ACEITA", "INICIAR", "EM_ANDAMENTO", "CONCLUIR", "CONCLUIDA", "CANCELAR", "CANCELADA");

    void detalheContratacao(long id) {
        int g = abrirModal(vazio("Carregando..."));
        async(() -> chamar("GET", "/contratacoes/" + id, null), c -> {
            if (g != geracaoModal) return;
            boolean noChat = "chat".equals(tela);
            Coluna x = new Coluna(0);
            Texto erro = erroTexto();
            Coluna areaAcao = new Coluna(0);
            JPanel acoes = fluxo(8, 8);
            for (Object a : LS(c, "acoesPermitidas")) {
                String acao = String.valueOf(a);
                Btn.E estilo = "CANCELAR".equals(acao) ? Btn.E.PERIGO : "NEGOCIAR".equals(acao) || "AVALIAR".equals(acao) ? Btn.E.AZUL : Btn.E.PRIM;
                acoes.add(new Btn(ROTULO_ACAO.getOrDefault(acao, acao), estilo, 1).ao(() -> executarAcao(c, acao, erro, areaAcao)));
            }
            if (acoes.getComponentCount() == 0) acoes.add(rotuloSimples("Nenhuma ação disponível para você agora.", F(Font.PLAIN, 14.5f), CINZA));
            x.por(fluxo(6, 6, seloStatus(S(c, "status")), selo(S(c, "servico", "tipo"))),
                    margem(h2(S(c, "servico", "titulo")), 8, 0, 8, 0),
                    margem(rico().t("Contratante: ", CINZA, false).t(S(c, "contratante", "nome"), TEXTO, true).t(" · Prestador: ", CINZA, false).t(S(c, "prestador", "nome"), TEXTO, true), 0, 0, 12, 0),
                    margem(new Rico(F(Font.PLAIN, 16)).t("Valor combinado: ", CINZA, false).t(dinheiro(D(c, "valorNegociado")), TEXTO, true)
                            .t(" · Forma de pagamento: ", CINZA, false).t(nz(S(c, "formaPagamento"), "ainda não definida"), TEXTO, true), 0, 0, 12, 0),
                    S(c, "observacoes") != null ? margem(meta("Observações: " + S(c, "observacoes")), 0, 0, 12, 0) : null,
                    meta("O pagamento acontece fora do app. Aqui só registramos o que foi combinado."),
                    margem(acoes, 14, 0, 0, 0), erro, margem(areaAcao, 10, 0, 0, 0));
            if (!noChat) x.add(margem(new Btn("Abrir conversa no chat", Btn.E.SEC, 1).ao(() -> { fecharModal(); conversaAberta = L(c, "id"); ir("chat"); }), 10, 0, 0, 0));
            abrirModal(x);
        }, e -> { if (g == geracaoModal) abrirModal(falha(e)); });
    }

    void executarAcao(Object c, String acao, Texto erro, Coluna area) {
        erro.setText("");
        long id = L(c, "id");
        Runnable depois = () -> {
            detalheContratacao(id);
            if ("chat".equals(tela) && Objects.equals(conversaAberta, id)) { assinaturaMsgs = ""; carregarMensagens(id, true); }
        };
        Consumer<Exception> falhou = e -> { erro.setText(msg(e)); modal.revalidate(); };
        if ("NEGOCIAR".equals(acao)) {
            Double v = D(c, "valorNegociado");
            Campo valor = new Campo("");
            valor.setText(v == null ? "" : String.valueOf(v).replaceAll("\\.0$", ""));
            Campo forma = limitar(new Campo(""), 60);
            forma.setText(nz(S(c, "formaPagamento"), ""));
            Btn salvar = new Btn("Salvar", Btn.E.PRIM, 1).ao(() -> {
                Double num;
                try { num = Double.parseDouble(valor.getText().trim().replace(",", ".")); } catch (NumberFormatException ex) { num = null; }
                if (num == null || num < 0) { erro.setText("Informe um valor válido."); modal.revalidate(); return; }
                Object corpo = mapa("valorNegociado", num, "formaPagamento", forma.getText().trim(), "observacoes", S(c, "observacoes"));
                async(() -> chamar("PUT", "/contratacoes/" + id, corpo), r -> depois.run(), falhou);
            });
            trocar(area, card(null).por(h3("Valor e forma de pagamento"),
                    duasColunas(campo("Valor (R$)", valor), campo("Forma (Pix, dinheiro...)", forma)), margem(salvar, 10, 0, 0, 0)));
        } else if ("AVALIAR".equals(acao)) {
            int[] nota = {5};
            JPanel estrelas = fluxo(4, 0);
            List<JLabel> ls = new ArrayList<>();
            for (int n = 1; n <= 5; n++) {
                final int k = n;
                JLabel s = rotuloSimples("★", new Font("Dialog", Font.PLAIN, 29), AMARELO);
                clicavel(s, () -> { nota[0] = k; for (int i = 0; i < ls.size(); i++) ls.get(i).setText(i < k ? "★" : "☆"); });
                ls.add(s);
                estrelas.add(s);
            }
            AreaTexto coment = limitar(new AreaTexto(""), 500);
            Btn enviar = new Btn("Enviar avaliação", Btn.E.PRIM, 1).ao(() -> {
                String t = coment.getText().trim();
                async(() -> chamar("POST", "/avaliacoes", mapa("contratacaoId", id, "nota", nota[0], "comentario", t.isEmpty() ? null : t)), r -> depois.run(), falhou);
            });
            trocar(area, card(null).por(h3("Avaliar o prestador"), estrelas, rotulo("Comentário (opcional)"), coment, margem(enviar, 10, 0, 0, 0)));
        } else {
            if ("CANCELAR".equals(acao) && JOptionPane.showConfirmDialog(this, "Cancelar esta contratação?", "NetUni", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
            async(() -> chamar("PUT", "/contratacoes/" + id + "/status", mapa("status", STATUS_DA_ACAO.get(acao))), r -> depois.run(), falhou);
        }
        modal.revalidate();
        modal.repaint();
    }

    // ================================================================ PERFIL (RF03, RF11, RF12)
    void telaPerfil() {
        Coluna pg = novaPagina();
        pg.add(vazio("Carregando..."));
        montarPerfil(meuId(), true, pg, geracao);
    }
    void verPerfilDe(long id) { montarPerfil(id, false, null, abrirModal(vazio("Carregando..."))); }

    void montarPerfil(long id, boolean proprio, Coluna pg, int g) {
        async(() -> todos(List.of(
                () -> chamar("GET", proprio ? "/usuarios/me" : "/usuarios/" + id, null),
                () -> chamar("GET", "/usuarios/" + id + "/avaliacoes", null),
                () -> chamar("GET", "/usuarios/" + id + "/portfolio", null),
                () -> chamar("GET", "/usuarios/" + id + "/servicos", null))), r -> {
            if (proprio ? g != geracao : g != geracaoModal) return;
            Object u = r[0], av = r[1];
            List<Object> port = LS(r[2]), servicos = LS(r[3]);
            Coluna h = new Coluna(0);
            String sub = nz(S(u, "curso"), "UNA") + (L(u, "semestre") > 0 ? " · " + L(u, "semestre") + "º semestre" : "") + (proprio && S(u, "email") != null ? " · " + S(u, "email") : "");
            h.add(margem(linha(16, new Avatar(S(u, "nome"), 72), flex(new Coluna(2).por(h2(S(u, "nome")), meta(sub)))), 0, 0, 8, 0));
            if (S(u, "descricao") != null && !S(u, "descricao").isBlank()) h.add(margem(p(S(u, "descricao")), 4, 0, 4, 0));
            long ativos = servicos.stream().filter(s -> !"ENCERRADO".equals(S(s, "status"))).count();
            long total = L(av, "total");
            Double media = D(av, "media");
            JPanel numeros = fluxo(22, 8,
                    numero(String.valueOf(ativos), "anúncios ativos"),
                    numero(String.valueOf(port.size()), "no portfólio"),
                    numero(total > 0 && media != null ? "★ " + String.format(Locale.US, "%.1f", media) : "-", Math.max(0, total) + " avaliações"));
            h.add(margem(numeros, 10, 0, 16, 0));
            if (proprio) h.add(margem(fluxo(new Btn("+ Publicar anúncio", Btn.E.PRIM, 0).ao(() -> formPublicar(null)),
                    new Btn("Minhas contratações", Btn.E.SEC, 0).ao(() -> ir("contratacoes"))), 0, 0, 14, 0));

            h.add(margem(h3("Anúncios publicados"), 6, 0, 6, 0));
            if (servicos.isEmpty()) h.add(meta("Nenhum."));
            for (Object s : servicos) {
                Rico txt = new Rico(F(Font.PLAIN, 16)).t(S(s, "titulo") + " · " + valorAnuncio(s), TEXTO, false);
                if ("ENCERRADO".equals(S(s, "status"))) txt.t(" · encerrado", CINZA, false, 14.5f);
                h.add(margem(new Coluna(4).por(fluxo(6, 4, selo(S(s, "tipo")), tagComunidade(M(s, "comunidade"))), txt), 4, 0, 6, 0));
            }
            h.add(margem(h3("Portfólio"), 16, 0, 6, 0));
            if (port.isEmpty()) h.add(meta("Ainda vazio. Cada serviço concluído entra aqui automaticamente."));
            Coluna cards = new Coluna(8);
            for (Object pi : port) cards.add(card(null).por(new Texto(S(pi, "titulo"), F(Font.BOLD, 16), TEXTO), meta(nz(S(pi, "descricao"), ""))));
            h.add(cards);
            h.add(margem(h3("Avaliações recebidas"), 16, 0, 6, 0));
            List<Object> avs = LS(av, "avaliacoes");
            if (avs.isEmpty()) h.add(meta("Nenhuma."));
            for (Object a : avs) {
                int n = (int) Math.max(0, Math.min(5, L(a, "nota")));
                Rico rr = new Rico(F(Font.PLAIN, 16)).t("★".repeat(n) + "☆".repeat(5 - n) + " ", AMARELO, false).t(S(a, "servicoTitulo"), TEXTO, true)
                        .t("\n" + S(a, "avaliadorNome") + (S(a, "comentario") != null ? ": " + S(a, "comentario") : ""), CINZA, false, 14.5f);
                h.add(margem(rr, 6, 0, 6, 0));
            }
            if (proprio) trocar(pg, card(null).por(h));
            else abrirModal(h);
        }, e -> {
            if (proprio) { if (g == geracao) trocar(pg, falha(e)); }
            else if (g == geracaoModal) abrirModal(falha(e));
        });
    }
    static JPanel numero(String valor, String rotulo) {
        JPanel p = painel(new GridLayout(2, 1));
        p.add(rotuloSimples(valor, F(Font.BOLD, 19), TEXTO));
        p.add(rotuloSimples(rotulo, F(Font.PLAIN, 13.5f), CINZA));
        return p;
    }

    // ================================================================ inicio
    void iniciar() {
        acordarApi();
        if (token != null) {
            async(() -> chamar("GET", "/usuarios/me", null), u -> entrar(mapa("token", token, "usuario", u)), e -> sair());
            return;
        }
        mostrar("landing");
    }

    public static void main(String[] args) {
        for (String a : args) if (a.startsWith("--api=")) apiArg = a.substring(6).trim().replaceAll("/+$", "");
        System.setProperty("awt.useSystemAAFontSettings", "on");
        SwingUtilities.invokeLater(() -> {
            UIManager.put("swing.boldMetal", Boolean.FALSE);
            try { UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName()); } catch (Exception ignorado) { }
            UIManager.put("ToolTip.background", PAINEL_FORTE);
            UIManager.put("ToolTip.foreground", TEXTO);
            UIManager.put("ToolTip.border", BorderFactory.createLineBorder(new Color(60, 85, 150)));
            NetUniApp ui = new NetUniApp();
            JFrame f = new JFrame("NetUni - serviços entre alunos da UNA");
            f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            f.setContentPane(ui);
            if (LOGO != null) f.setIconImage(LOGO);
            f.pack();
            f.setMinimumSize(new Dimension(340, 560));
            f.setLocationRelativeTo(null);
            f.setVisible(true);
            ui.iniciar();
        });
    }

    // ================================================================ JSON (sem bibliotecas externas)
    static final class Json {
        private final String s;
        private int i;
        private Json(String s) { this.s = s; }
        static Object ler(String s) { Json j = new Json(s); Object v = j.valor(); j.ws(); return v; }
        private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
        private Object valor() {
            ws();
            char c = s.charAt(i);
            switch (c) {
                case '{': return obj();
                case '[': return arr();
                case '"': return str();
                case 't': i += 4; return Boolean.TRUE;
                case 'f': i += 5; return Boolean.FALSE;
                case 'n': i += 4; return null;
                default: return num();
            }
        }
        private Map<String, Object> obj() {
            Map<String, Object> m = new LinkedHashMap<>();
            i++; ws();
            if (s.charAt(i) == '}') { i++; return m; }
            while (true) {
                ws(); String k = str(); ws(); i++;   // ':'
                m.put(k, valor()); ws();
                if (s.charAt(i++) == '}') return m;
            }
        }
        private List<Object> arr() {
            List<Object> l = new ArrayList<>();
            i++; ws();
            if (s.charAt(i) == ']') { i++; return l; }
            while (true) {
                l.add(valor()); ws();
                if (s.charAt(i++) == ']') return l;
            }
        }
        private String str() {
            StringBuilder b = new StringBuilder();
            i++;
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c != '\\') { b.append(c); continue; }
                char e = s.charAt(i++);
                switch (e) {
                    case 'n' -> b.append('\n');
                    case 't' -> b.append('\t');
                    case 'r' -> b.append('\r');
                    case 'b' -> b.append('\b');
                    case 'f' -> b.append('\f');
                    case 'u' -> { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                    default -> b.append(e);
                }
            }
        }
        private Object num() {
            int ini = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            String t = s.substring(ini, i);
            if (t.contains(".") || t.contains("e") || t.contains("E")) return Double.parseDouble(t);
            try { return Long.parseLong(t); } catch (NumberFormatException e) { return Double.parseDouble(t); }
        }
        static String escrever(Object o) {
            if (o == null) return "null";
            if (o instanceof String str) return aspas(str);
            if (o instanceof Number || o instanceof Boolean) return String.valueOf(o);
            StringBuilder b = new StringBuilder();
            if (o instanceof Map<?, ?> m) {
                b.append('{');
                boolean prim = true;
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    if (!prim) b.append(',');
                    prim = false;
                    b.append(aspas(String.valueOf(e.getKey()))).append(':').append(escrever(e.getValue()));
                }
                return b.append('}').toString();
            }
            if (o instanceof Collection<?> l) {
                b.append('[');
                boolean prim = true;
                for (Object x : l) { if (!prim) b.append(','); prim = false; b.append(escrever(x)); }
                return b.append(']').toString();
            }
            return aspas(String.valueOf(o));
        }
        static String aspas(String s) {
            StringBuilder b = new StringBuilder("\"");
            for (char c : s.toCharArray()) {
                switch (c) {
                    case '"' -> b.append("\\\"");
                    case '\\' -> b.append("\\\\");
                    case '\n' -> b.append("\\n");
                    case '\r' -> b.append("\\r");
                    case '\t' -> b.append("\\t");
                    default -> { if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
                }
            }
            return b.append('"').toString();
        }
    }
}
