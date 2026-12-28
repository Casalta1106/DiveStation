package br.com.divestation.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.util.Log;

import com.google.android.gms.tasks.OnCompleteListener;
import com.google.android.gms.tasks.Task;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Pattern;

/**
 * Avisos da Central. O aparelho guarda uma chave própria, recebida depois do login, que só serve para avisos:
 * não abre chamados nem dá acesso ao sistema.
 */
final class Avisos {
    private static final String TAG = "Avisos";
    private static final int JOB = 71;
    private static final String C_URGENTE = "urgente", C_NORMAL = "chamados";
    private static final Pattern ROTA = Pattern.compile("^#/[a-z]{1,20}(/[0-9]{1,10})?$");
    private static final Pattern CHAVE = Pattern.compile("^[a-f0-9]{64}$");

    private Avisos() { }

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("avisos", Context.MODE_PRIVATE); }

    static boolean ativo(Context c) { return BuildConfig.AVISOS && !p(c).getString("chave", "").isEmpty(); }

    static boolean rotaValida(String r) { return r != null && ROTA.matcher(r).matches(); }

    static void criarCanais(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel u = new NotificationChannel(C_URGENTE, "Urgentes", NotificationManager.IMPORTANCE_HIGH);
        u.setDescription("Chamados críticos e prazos vencidos");
        u.enableVibration(true);
        NotificationChannel n = new NotificationChannel(C_NORMAL, "Chamados", NotificationManager.IMPORTANCE_HIGH);
        n.setDescription("Chamados novos, respostas e prazos perto de vencer");
        nm.createNotificationChannel(u);
        nm.createNotificationChannel(n);
    }

    /** Resposta de app_registrar: {chave, ultimo, firebase}. */
    static void ligar(Context c, JSONObject j) {
        String chave = j.optString("chave", "");
        if (!BuildConfig.AVISOS || !CHAVE.matcher(chave).matches()) return;
        SharedPreferences.Editor e = p(c).edit().clear().putString("chave", chave).putInt("ultimo", j.optInt("ultimo", 0));
        JSONObject f = j.optJSONObject("firebase");
        if (f != null) e.putString("firebase", f.toString());
        e.commit();
        iniciarFirebase(c);
        agendar(c);
    }

    static void desligar(final Context c) {
        final String chave = p(c).getString("chave", "");
        p(c).edit().clear().commit();
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        js.cancel(JOB);
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancelAll();
        if (chave.isEmpty()) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try { chamar("app_sair", "", chave, new JSONObject()); } catch (Exception ignorar) { }
            }
        }, "avisos-sair").start();
    }

    static void agendar(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js.getPendingJob(JOB) != null) return;
        JobInfo ji = new JobInfo.Builder(JOB, new ComponentName(c, AvisosJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(true)
                .build();
        js.schedule(ji);
    }

    /* ------------------------------------------------------------------ Firebase */

    static void iniciarFirebase(final Context c) {
        String s = p(c).getString("firebase", "");
        if (s.isEmpty() || !ativo(c)) return;
        try {
            if (FirebaseApp.getApps(c).isEmpty()) {
                JSONObject f = new JSONObject(s);
                FirebaseApp.initializeApp(c.getApplicationContext(), new FirebaseOptions.Builder()
                        .setProjectId(f.getString("projectId"))
                        .setApplicationId(f.getString("appId"))
                        .setApiKey(f.getString("apiKey"))
                        .setGcmSenderId(f.getString("senderId"))
                        .build());
            }
            FirebaseMessaging.getInstance().getToken().addOnCompleteListener(new OnCompleteListener<String>() {
                @Override
                public void onComplete(Task<String> t) {
                    if (t.isSuccessful() && t.getResult() != null) enviarToken(c, t.getResult());
                }
            });
        } catch (Exception e) {
            Log.w(TAG, "Firebase indisponível; seguem os avisos a cada 15 minutos.", e);
        }
    }

    static void enviarToken(final Context c, final String token) {
        if (!ativo(c) || token.equals(p(c).getString("token", ""))) return;
        final String chave = p(c).getString("chave", "");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (chamar("app_token", "", chave, new JSONObject().put("fcm", token)) != null) p(c).edit().putString("token", token).apply();
                } catch (Exception e) {
                    Log.w(TAG, "Token não enviado; tenta de novo na próxima abertura.", e);
                }
            }
        }, "avisos-token").start();
    }

    /* ------------------------------------------------------------------ consulta */

    static void buscar(Context c) {
        if (!ativo(c)) return;
        SharedPreferences sp = p(c);
        try {
            JSONObject j = chamar("app_avisos", "&desde=" + sp.getInt("ultimo", 0) + "&pacote=" + c.getPackageName(), sp.getString("chave", ""), null);
            if (j == null) return;
            JSONArray l = j.optJSONArray("avisos");
            int maior = sp.getInt("ultimo", 0);
            for (int i = 0; l != null && i < l.length(); i++) {
                JSONObject a = l.getJSONObject(i);
                mostrar(c, a.getInt("id"), a.optString("titulo"), a.optString("texto"), a.optString("rota"), a.optBoolean("urgente"));
                maior = Math.max(maior, a.getInt("id"));
            }
            if (l == null || l.length() < 30) maior = Math.max(maior, j.optInt("ultimo", maior));
            SharedPreferences.Editor e = sp.edit().putInt("ultimo", maior);
            JSONObject f = j.optJSONObject("firebase");
            if (f != null && !f.toString().equals(sp.getString("firebase", ""))) e.putString("firebase", f.toString()).remove("token");
            else if (f != null && !j.optBoolean("tem_token")) e.remove("token");
            e.commit();
            if (f != null) iniciarFirebase(c);
        } catch (NaoAutorizado e) {
            sp.edit().clear().commit();      /* acesso cortado ou aparelho removido: o próximo login liga de novo */
            ((JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).cancel(JOB);
        } catch (Exception e) {
            Log.w(TAG, "Consulta de avisos falhou; tenta de novo mais tarde.", e);
        }
    }

    private static class NaoAutorizado extends Exception { }

    private static JSONObject chamar(String acao, String query, String chave, JSONObject corpo) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL("https://" + BuildConfig.INICIO_HOST + BuildConfig.CAMINHO + "api.php?acao=" + acao + query).openConnection();
        try {
            h.setConnectTimeout(10000);
            h.setReadTimeout(15000);
            h.setInstanceFollowRedirects(false);
            h.setRequestProperty("User-Agent", "DiveStationApp/2.0");
            h.setRequestProperty("X-App-Chave", chave);
            if (corpo != null) {
                h.setRequestMethod("POST");
                h.setDoOutput(true);
                h.setRequestProperty("X-SUP", "1");
                h.setRequestProperty("Content-Type", "application/json");
                OutputStream o = h.getOutputStream();
                try { o.write(corpo.toString().getBytes("UTF-8")); } finally { o.close(); }
            }
            int cod = h.getResponseCode();
            if (cod == 401) throw new NaoAutorizado();
            if (cod != 200) return null;
            InputStream in = h.getInputStream();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0 && b.size() < 512 * 1024; ) b.write(buf, 0, n);
            return new JSONObject(b.toString("UTF-8"));
        } finally {
            h.disconnect();
        }
    }

    /* ------------------------------------------------------------------ notificação */

    /** O mesmo aviso pode chegar pelos dois caminhos; só aparece uma vez. */
    static synchronized void mostrar(Context c, int id, String titulo, String texto, String rota, boolean urgente) {
        if (id <= 0 || titulo == null || titulo.isEmpty()) return;
        SharedPreferences sp = p(c);
        String vistos = sp.getString("vistos", ",");
        if (vistos.contains("," + id + ",")) return;
        vistos += id + ",";
        if (vistos.length() > 1200) vistos = vistos.substring(vistos.indexOf(',', vistos.length() - 900));
        sp.edit().putString("vistos", vistos).commit();

        Intent abrir = new Intent(c, MainActivity.class);
        abrir.setAction("aviso." + id);
        abrir.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (rotaValida(rota)) abrir.putExtra("rota", rota);
        PendingIntent pi = PendingIntent.getActivity(c, id, abrir, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification publica = montar(c, urgente).setContentTitle(c.getString(R.string.app_name)).setContentText("Você tem um aviso novo").build();
        Notification n = montar(c, urgente)
                .setContentTitle(titulo)
                .setContentText(texto)
                .setStyle(new Notification.BigTextStyle().bigText(texto))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE)     /* tela bloqueada não mostra o assunto, se o celular estiver assim */
                .setPublicVersion(publica)
                .build();
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(id, n);
    }

    @SuppressWarnings("deprecation")
    private static Notification.Builder montar(Context c, boolean urgente) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, urgente ? C_URGENTE : C_NORMAL)
                : new Notification.Builder(c).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
        return b.setSmallIcon(R.drawable.ic_aviso).setColor(Color.parseColor("#0E8F9E"));
    }
}
