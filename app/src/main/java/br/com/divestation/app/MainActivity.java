package br.com.divestation.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.DownloadManager;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Message;
import android.os.Parcelable;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Casca (WebView) dos três apps do DiveStation.
 * - Escolas: sem endereço fixo, pede o código da escola na primeira abertura (ex.: estacao).
 * - Suporte e Painel: abrem sempre o endereço definido no build (INICIO_HOST + CAMINHO).
 */
public class MainActivity extends Activity {

    private static final int REQ_ARQUIVO = 1001;
    private static final int REQ_AVISOS = 1002;
    private static final int NAVY = Color.parseColor("#0F2A43");
    private static final int TEAL = Color.parseColor("#0E8F9E");
    private static final Pattern CODIGO = Pattern.compile("^[a-z][a-z0-9]{1,23}$");
    private static final Pattern HOST = Pattern.compile("^[a-z0-9]([a-z0-9.-]{0,188}[a-z0-9])?$");

    private FrameLayout raiz;
    private WebView web;
    private FrameLayout popupBox;
    private WebView popup;
    private String host = "";
    private boolean travado;

    private ValueCallback<Uri[]> envioArquivo;
    private File cameraArquivo;
    private Uri cameraUri;

    private final Set<Long> downloads = new HashSet<Long>();
    private BroadcastReceiver receptorDownload;

    /* ------------------------------------------------------------------ ciclo de vida */

    @Override
    protected void onCreate(android.os.Bundle estado) {
        super.onCreate(estado);
        raiz = new FrameLayout(this);
        raiz.setBackgroundColor(NAVY);
        setContentView(raiz);
        respeitarBarras();

        travado = !BuildConfig.INICIO_HOST.isEmpty();
        host = travado ? BuildConfig.INICIO_HOST : prefs().getString("host", "");

        limparCacheCamera();
        registrarReceptorDownload();

        if (host.isEmpty()) mostrarEscolha(null);
        else abrirEscola();
    }

    /** Toque num aviso com o app já aberto. */
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        String rota = rotaDoAviso();
        if (rota.isEmpty() || web == null || host.isEmpty()) return;
        fecharPopup();
        web.loadUrl(base() + rota);
    }

    /** Tela pedida pelo aviso (ex.: #/chamado/12). Só aceita o formato conhecido. */
    private String rotaDoAviso() {
        Intent i = getIntent();
        String r = i == null ? null : i.getStringExtra("rota");
        if (i != null) i.removeExtra("rota");
        return Avisos.rotaValida(r) ? r : "";
    }

    private String base() {
        return "https://" + host + BuildConfig.CAMINHO;
    }

    /** Do Android 15 em diante o app ocupa a tela toda: afasta o conteúdo das barras do sistema e do teclado. */
    private void respeitarBarras() {
        if (Build.VERSION.SDK_INT < 35) return;
        raiz.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets wi) {
                Insets i = wi.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        CookieManager.getInstance().flush();
        if (web != null) web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (receptorDownload != null) {
            try { unregisterReceiver(receptorDownload); } catch (Exception ignorar) { }
        }
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (popupBox != null) { fecharPopup(); return; }
        if (web != null && web.getParent() == raiz && web.canGoBack()) { web.goBack(); return; }
        super.onBackPressed();
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("divestation", MODE_PRIVATE);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /* ------------------------------------------------------------------ escolha da escola */

    private void mostrarEscolha(String erro) {
        raiz.removeAllViews();

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(28), dp(40), dp(28), dp(28));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo_claro);
        logo.setAdjustViewBounds(true);
        LinearLayout.LayoutParams lpLogo = new LinearLayout.LayoutParams(dp(260), ViewGroup.LayoutParams.WRAP_CONTENT);
        lpLogo.bottomMargin = dp(28);
        col.addView(logo, lpLogo);

        TextView t = new TextView(this);
        t.setText("Informe o código da sua escola");
        t.setTextColor(Color.WHITE);
        t.setTextSize(17);
        t.setGravity(Gravity.CENTER);
        col.addView(t);

        TextView dica = new TextView(this);
        dica.setText("É a primeira parte do endereço do sistema. Exemplo: para estacao." + BuildConfig.DOMINIO_BASE + ", digite estacao.");
        dica.setTextColor(Color.parseColor("#9FC0D2"));
        dica.setTextSize(13);
        dica.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpDica = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpDica.topMargin = dp(8);
        lpDica.bottomMargin = dp(18);
        col.addView(dica, lpDica);

        final EditText campo = new EditText(this);
        campo.setHint("código da escola");
        campo.setHintTextColor(Color.parseColor("#7B93A6"));
        campo.setTextColor(Color.WHITE);
        campo.setSingleLine(true);
        campo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_URI);
        campo.setImeOptions(EditorInfo.IME_ACTION_GO);
        campo.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable fundoCampo = new GradientDrawable();
        fundoCampo.setColor(Color.parseColor("#1B3D59"));
        fundoCampo.setCornerRadius(dp(10));
        fundoCampo.setStroke(dp(1), Color.parseColor("#2F5675"));
        campo.setBackground(fundoCampo);
        col.addView(campo, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView msg = new TextView(this);
        msg.setTextColor(Color.parseColor("#FF8A80"));
        msg.setTextSize(13);
        msg.setGravity(Gravity.CENTER);
        msg.setText(erro == null ? "" : erro);
        LinearLayout.LayoutParams lpMsg = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpMsg.topMargin = dp(8);
        col.addView(msg, lpMsg);

        Button entrar = new Button(this);
        entrar.setText("Entrar");
        entrar.setTextColor(Color.WHITE);
        entrar.setAllCaps(false);
        GradientDrawable fundoBotao = new GradientDrawable();
        fundoBotao.setColor(TEAL);
        fundoBotao.setCornerRadius(dp(10));
        entrar.setBackground(fundoBotao);
        LinearLayout.LayoutParams lpBtn = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lpBtn.topMargin = dp(14);
        col.addView(entrar, lpBtn);

        final Runnable enviar = new Runnable() {
            @Override
            public void run() {
                String h = interpretarEscola(campo.getText().toString());
                if (h == null) {
                    msg.setText("Código inválido. Use só letras minúsculas e números (ex.: estacao).");
                    return;
                }
                host = h;
                prefs().edit().putString("host", h).apply();
                abrirEscola();
            }
        };
        entrar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { enviar.run(); }
        });
        campo.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int acao, android.view.KeyEvent ev) {
                enviar.run();
                return true;
            }
        });

        android.widget.ScrollView rolagem = new android.widget.ScrollView(this);
        rolagem.setFillViewport(true);
        rolagem.addView(col, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        raiz.addView(rolagem, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Aceita "estacao", "estacao.divestation.com.br" ou "https://estacao.divestation.com.br/". Devolve o host ou null. */
    private String interpretarEscola(String entrada) {
        if (entrada == null) return null;
        String s = entrada.trim().toLowerCase(Locale.ROOT);
        s = s.replaceFirst("^https?://", "");
        int barra = s.indexOf('/');
        if (barra >= 0) s = s.substring(0, barra);
        if (s.isEmpty()) return null;
        if (s.indexOf('.') < 0) {
            if (!CODIGO.matcher(s).matches()) return null;
            s = s + "." + BuildConfig.DOMINIO_BASE;
        }
        return HOST.matcher(s).matches() ? s : null;
    }

    /* ------------------------------------------------------------------ WebView */

    private void abrirEscola() {
        raiz.removeAllViews();
        if (web == null) {
            web = new WebView(this);
            configurar(web);
        }
        if (web.getParent() != null) ((ViewGroup) web.getParent()).removeView(web);
        raiz.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        web.clearHistory();
        web.loadUrl(base() + rotaDoAviso());
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void configurar(WebView w) {
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setBuiltInZoomControls(false);
        s.setSupportZoom(false);
        s.setTextZoom(100);
        s.setUserAgentString(s.getUserAgentString() + " DiveStationApp/2.0");
        w.setBackgroundColor(Color.WHITE);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(w, false);

        w.addJavascriptInterface(new Ponte(), "DiveStationApp");
        w.setWebViewClient(new Cliente());
        w.setWebChromeClient(new Chrome());
        w.setDownloadListener(new android.webkit.DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition, String mimetype, long tamanho) {
                tratarDownload(url, userAgent, contentDisposition, mimetype);
            }
        });
    }

    private class Cliente extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
            return desviarLink(req.getUrl());
        }

        @Override
        public void onPageFinished(WebView v, String url) {
            CookieManager.getInstance().flush();
            /* o WebView não imprime sozinho: encaminha window.print() para a impressão do Android */
            v.evaluateJavascript("window.print=function(){DiveStationApp.imprimir();};", null);
        }

        @Override
        public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError erro) {
            if (req.isForMainFrame() && v == web) mostrarErro();
        }
    }

    /** true = o app tratou (abriu fora); false = deixa o WebView carregar. */
    private boolean desviarLink(Uri u) {
        String esq = u.getScheme();
        if (esq == null) return false;
        esq = esq.toLowerCase(Locale.ROOT);
        if (esq.equals("https") || esq.equals("http")) {
            String h = u.getHost();
            String c = u.getPath() == null ? "/" : u.getPath();
            if (h != null && h.equalsIgnoreCase(host) && (c + "/").startsWith(BuildConfig.CAMINHO)) return false;
        } else if (esq.equals("blob") || esq.equals("data") || esq.equals("about") || esq.equals("javascript")) {
            return false;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (Exception e) {
            Toast.makeText(this, "Não há aplicativo para abrir este link.", Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    private void mostrarErro() {
        StringBuilder h = new StringBuilder();
        h.append("<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>");
        h.append("<body style='margin:0;background:#0F2A43;color:#fff;font-family:sans-serif;text-align:center;padding:60px 24px'>");
        h.append("<h2 style='margin:0 0 10px'>Sem conexão</h2>");
        h.append("<p style='opacity:.75;line-height:1.5'>Não consegui abrir ").append(BuildConfig.SISTEMA).append(".<br>Confira sua internet e tente de novo.</p>");
        h.append("<p><button onclick='DiveStationApp.recarregar()' style='background:#0E8F9E;color:#fff;border:0;border-radius:10px;padding:14px 26px;font-size:16px'>Tentar de novo</button></p>");
        if (!travado) {
            h.append("<p><button onclick='DiveStationApp.trocarEscola()' style='background:transparent;color:#9FC0D2;border:1px solid #2F5675;border-radius:10px;padding:10px 20px;font-size:14px'>Trocar de escola</button></p>");
        }
        h.append("</body></html>");
        web.loadDataWithBaseURL(base(), h.toString(), "text/html", "UTF-8", null);
    }

    /* ------------------------------------------------------------------ janelas extras (window.open) */

    private class Chrome extends WebChromeClient {
        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
            abrirPopup();
            WebView.WebViewTransport transporte = (WebView.WebViewTransport) resultMsg.obj;
            transporte.setWebView(popup);
            resultMsg.sendToTarget();
            return true;
        }

        @Override
        public void onCloseWindow(WebView janela) {
            fecharPopup();
        }

        @Override
        public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> retorno, FileChooserParams params) {
            return escolherArquivo(retorno, params);
        }
    }

    private void abrirPopup() {
        fecharPopup();
        popupBox = new FrameLayout(this);
        popupBox.setBackgroundColor(Color.WHITE);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        Button fechar = new Button(this);
        fechar.setText("Fechar");
        fechar.setAllCaps(false);
        fechar.setTextColor(Color.WHITE);
        fechar.setBackgroundColor(NAVY);
        fechar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { fecharPopup(); }
        });
        col.addView(fechar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        popup = new WebView(this);
        configurar(popup);
        col.addView(popup, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        popupBox.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        raiz.addView(popupBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void fecharPopup() {
        if (popupBox != null) {
            raiz.removeView(popupBox);
            popupBox = null;
        }
        if (popup != null) {
            try { popup.destroy(); } catch (Exception ignorar) { }
            popup = null;
        }
    }

    /* ------------------------------------------------------------------ envio de arquivos e câmera */

    private boolean escolherArquivo(ValueCallback<Uri[]> retorno, WebChromeClient.FileChooserParams params) {
        if (envioArquivo != null) envioArquivo.onReceiveValue(null);
        envioArquivo = retorno;

        Intent conteudo = params.createIntent();
        boolean imagem = false;
        String[] tipos = params.getAcceptTypes();
        if (tipos != null) {
            for (String t : tipos) {
                if (t != null && t.startsWith("image/")) { imagem = true; break; }
            }
        }

        if (params.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) conteudo.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);

        Intent escolha = Intent.createChooser(conteudo, "Escolher arquivo");
        if (imagem) {
            Intent cam = criarIntentCamera();
            if (cam != null) escolha.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Parcelable[]{cam});
        }
        try {
            startActivityForResult(escolha, REQ_ARQUIVO);
        } catch (Exception e) {
            envioArquivo = null;
            retorno.onReceiveValue(null);
            Toast.makeText(this, "Não foi possível abrir o seletor de arquivos.", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private Intent criarIntentCamera() {
        try {
            File dir = new File(getCacheDir(), "camera");
            if (!dir.exists()) dir.mkdirs();
            cameraArquivo = new File(dir, "foto_" + System.currentTimeMillis() + ".jpg");
            cameraUri = Uri.parse("content://" + getPackageName() + ".camera/" + cameraArquivo.getName());
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, cameraUri);
            i.setClipData(ClipData.newRawUri("foto", cameraUri));
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return i;
        } catch (Exception e) {
            cameraArquivo = null;
            cameraUri = null;
            return null;
        }
    }

    private void limparCacheCamera() {
        try {
            File dir = new File(getCacheDir(), "camera");
            File[] arqs = dir.listFiles();
            if (arqs != null) for (File f : arqs) f.delete();
        } catch (Exception ignorar) { }
    }

    @Override
    protected void onActivityResult(int req, int resultado, Intent dados) {
        super.onActivityResult(req, resultado, dados);
        if (req != REQ_ARQUIVO) return;
        if (envioArquivo == null) return;
        Uri[] saida = null;
        if (resultado == RESULT_OK) {
            if (dados != null && dados.getClipData() != null && dados.getClipData().getItemCount() > 0) {
                saida = new Uri[dados.getClipData().getItemCount()];
                for (int i = 0; i < saida.length; i++) saida[i] = dados.getClipData().getItemAt(i).getUri();
            } else if (dados != null && dados.getData() != null) {
                saida = WebChromeClient.FileChooserParams.parseResult(resultado, dados);
            } else if (cameraArquivo != null && cameraArquivo.exists() && cameraArquivo.length() > 0 && cameraUri != null) {
                saida = new Uri[]{cameraUri};
            }
        }
        envioArquivo.onReceiveValue(saida);
        envioArquivo = null;
    }

    /* ------------------------------------------------------------------ downloads */

    private void registrarReceptorDownload() {
        receptorDownload = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
                if (id < 0 || !downloads.remove(id)) return;
                abrirBaixado(id);
            }
        };
        IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receptorDownload, f, Context.RECEIVER_EXPORTED);
        else registerReceiver(receptorDownload, f);
    }

    private void abrirBaixado(long id) {
        try {
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            Uri uri = dm.getUriForDownloadedFile(id);
            String mime = dm.getMimeTypeForDownloadedFile(id);
            if (uri == null) {
                Toast.makeText(this, "Não foi possível baixar o arquivo.", Toast.LENGTH_LONG).show();
                return;
            }
            Intent ver = new Intent(Intent.ACTION_VIEW);
            ver.setDataAndType(uri, mime == null ? "*/*" : mime);
            ver.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(ver);
        } catch (Exception e) {
            Toast.makeText(this, "Arquivo baixado. Abra pelo aplicativo Arquivos (pasta Downloads).", Toast.LENGTH_LONG).show();
        }
    }

    private void tratarDownload(String url, String userAgent, String contentDisposition, String mime) {
        if (url.startsWith("blob:")) { baixarBlob(url, contentDisposition, mime); return; }
        if (url.startsWith("data:")) { salvarDataUrl(url, URLUtil.guessFileName(url, contentDisposition, mime)); return; }
        try {
            String nome = URLUtil.guessFileName(url, contentDisposition, mime);
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null) r.addRequestHeader("Cookie", cookie);
            if (userAgent != null) r.addRequestHeader("User-Agent", userAgent);
            if (mime != null && !mime.isEmpty()) r.setMimeType(mime);
            r.setTitle(nome);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            if (Build.VERSION.SDK_INT >= 29) r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, nome);
            else r.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, nome);
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            downloads.add(dm.enqueue(r));
            Toast.makeText(this, "Baixando " + nome + "…", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível baixar o arquivo.", Toast.LENGTH_LONG).show();
        }
        /* a janela extra aberta só para o download não deve ficar em branco na tela */
        if (popup != null) fecharPopup();
    }

    /** blob: só existe dentro da página; busca o conteúdo pelo JavaScript e devolve ao app em base64. */
    private void baixarBlob(String url, String contentDisposition, String mime) {
        String nome = URLUtil.guessFileName(url, contentDisposition, mime);
        String js = "(function(){fetch(" + JSONObject.quote(url) + ").then(function(r){return r.blob();}).then(function(b){"
                + "var f=new FileReader();f.onloadend=function(){DiveStationApp.salvarArquivo(f.result," + JSONObject.quote(nome) + ");};"
                + "f.readAsDataURL(b);});})();";
        WebView alvo = popup != null ? popup : web;
        if (alvo != null) alvo.evaluateJavascript(js, null);
    }

    private void salvarDataUrl(String dataUrl, String nome) {
        try {
            int v = dataUrl.indexOf(',');
            if (v < 0) throw new IllegalArgumentException("data url inválida");
            String meta = dataUrl.substring(0, v);
            byte[] bin = Base64.decode(dataUrl.substring(v + 1), Base64.DEFAULT);
            String mime = meta.replaceFirst("^data:", "").replaceFirst(";.*$", "");
            if (mime.isEmpty()) mime = "application/octet-stream";
            String limpo = nome.replaceAll("[^A-Za-z0-9 ._-]", "_");
            if (limpo.isEmpty()) limpo = "arquivo";
            Uri uri = gravarEmDownloads(limpo, mime, bin);
            if (uri != null && (mime.equals("application/pdf") || mime.startsWith("image/"))) {
                Intent ver = new Intent(Intent.ACTION_VIEW);
                ver.setDataAndType(uri, mime);
                ver.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                try { startActivity(ver); } catch (Exception ignorar) { }
            }
            Toast.makeText(this, "Salvo em Downloads: " + limpo, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível salvar o arquivo.", Toast.LENGTH_LONG).show();
        }
    }

    private Uri gravarEmDownloads(String nome, String mime, byte[] bin) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, nome);
            cv.put(MediaStore.Downloads.MIME_TYPE, mime);
            cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new Exception("sem destino");
            OutputStream os = getContentResolver().openOutputStream(uri);
            try { os.write(bin); } finally { os.close(); }
            return uri;
        }
        File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        File f = new File(dir, nome);
        java.io.FileOutputStream os = new java.io.FileOutputStream(f);
        try { os.write(bin); } finally { os.close(); }
        return null;
    }

    /* ------------------------------------------------------------------ ponte JavaScript ↔ app */

    /** Só as páginas da escola ficam dentro do WebView (links externos abrem fora), então a ponte não é exposta a terceiros. */
    private class Ponte {
        @JavascriptInterface
        public void imprimir() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        WebView alvo = popup != null ? popup : web;
                        PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                        PrintDocumentAdapter adaptador = alvo.createPrintDocumentAdapter("DiveStation");
                        pm.print("DiveStation", adaptador, null);
                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this, "Não foi possível imprimir.", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        @JavascriptInterface
        public void salvarArquivo(final String dataUrl, final String nome) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() { salvarDataUrl(dataUrl, nome); }
            });
        }

        /* ---------- avisos (só no app que tem AVISOS) ---------- */

        @JavascriptInterface
        public boolean temAvisos() { return Avisos.ativo(MainActivity.this); }

        @JavascriptInterface
        public String modelo() { return (Build.MANUFACTURER + " " + Build.MODEL).trim(); }

        @JavascriptInterface
        public String pacote() { return getPackageName(); }

        @JavascriptInterface
        public void ativarAvisos(String json) {
            try { Avisos.ligar(getApplicationContext(), new JSONObject(json)); } catch (Exception e) { return; }
            pedirPermissao();
        }

        @JavascriptInterface
        public void pararAvisos() { Avisos.desligar(getApplicationContext()); }

        /** Android 13+: o sistema pergunta uma vez se o app pode notificar. */
        @JavascriptInterface
        public void pedirPermissao() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (!BuildConfig.AVISOS || Build.VERSION.SDK_INT < 33 || isFinishing()) return;
                    if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
                    if (prefs().getBoolean("perguntou_avisos", false)) return;
                    prefs().edit().putBoolean("perguntou_avisos", true).apply();
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, REQ_AVISOS);
                }
            });
        }

        /** Para a página avisar quando as notificações estão desligadas no celular. */
        @JavascriptInterface
        public boolean podeNotificar() {
            return ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).areNotificationsEnabled();
        }

        @JavascriptInterface
        public void abrirAjustesAvisos() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Intent i = Build.VERSION.SDK_INT >= 26
                                ? new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName())
                                : new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
                        startActivity(i);
                    } catch (Exception ignorar) { }
                }
            });
        }

        @JavascriptInterface
        public boolean podeTrocar() {
            return !travado;
        }

        @JavascriptInterface
        public void trocarEscola() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (travado) return;
                    fecharPopup();
                    prefs().edit().remove("host").apply();
                    host = "";
                    CookieManager.getInstance().removeAllCookies(null);
                    if (web != null) {
                        web.loadUrl("about:blank");
                        web.clearHistory();
                    }
                    mostrarEscolha(null);
                }
            });
        }

        @JavascriptInterface
        public void recarregar() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (web != null) web.loadUrl(base());
                }
            });
        }
    }
}
