package br.com.divestation.app;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Map;

/** Aviso na hora, entregue pelo Firebase. */
public class AvisosPush extends FirebaseMessagingService {
    @Override
    public void onNewToken(String token) {
        Avisos.enviarToken(this, token);
    }

    @Override
    public void onMessageReceived(RemoteMessage m) {
        if (!Avisos.ativo(this)) return;
        Map<String, String> d = m.getData();
        int id;
        try { id = Integer.parseInt(String.valueOf(d.get("id"))); } catch (NumberFormatException e) { return; }
        Avisos.mostrar(this, id, d.get("titulo"), d.get("texto"), d.get("rota"), "1".equals(d.get("urgente")));
    }
}
