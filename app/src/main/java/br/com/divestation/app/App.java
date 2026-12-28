package br.com.divestation.app;

import android.app.Application;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        if (!BuildConfig.AVISOS) return;
        Avisos.criarCanais(this);
        /* o aviso pode acordar o app sem abrir tela: o Firebase precisa estar pronto aqui */
        Avisos.iniciarFirebase(this);
        if (Avisos.ativo(this)) Avisos.agendar(this);
    }
}
