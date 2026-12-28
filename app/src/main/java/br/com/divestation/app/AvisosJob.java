package br.com.divestation.app;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** A cada 15 minutos (o Android pode atrasar) pergunta ao servidor se há avisos. Garante a entrega mesmo sem Firebase. */
public class AvisosJob extends JobService {
    @Override
    public boolean onStartJob(final JobParameters p) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try { Avisos.buscar(getApplicationContext()); } finally { jobFinished(p, false); }
            }
        }, "avisos").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) {
        return true;
    }
}
