package com.wanderstest3.termuxjavautils.ui.mods;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.Toast;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.wanderstest3.termuxjavautils.build.GitUrl;
import com.wanderstest3.termuxjavautils.build.ModRequest;
import com.wanderstest3.termuxjavautils.build.ScriptBuilder;
import com.wanderstest3.termuxjavautils.job.BuildService;
import com.wanderstest3.termuxjavautils.job.JobManager;
import com.wanderstest3.termuxjavautils.termux.TermuxBridge;
import com.wanderstest3.termuxjavautils.ui.common.BaseActivity;
import com.wanderstest3.termuxjavautils.ui.common.FilePicker;
import com.wanderstest3.termuxjavautils.ui.common.JobPanel;
import com.wanderstest3.termuxjavautils.ui.common.Ui;
import com.wanderstest3.termuxjavautils.ui.setup.SetupActivity;
import com.wanderstest3.termuxjavautils.util.Prefs;
import java.io.BufferedReader;
import java.io.InputStreamReader;

public class ModActivity extends BaseActivity implements JobManager.Listener {

    private static final int ID_GIT = 9201;
    private static final int ID_ZIP = 9202;
    private static final String MODS_REPO = "https://github.com/WandersTest3/Pojarush_Test3-Mods";

    private LinearLayout warnHolder;
    private RadioGroup rgSource;
    private LinearLayout groupGit;
    private LinearLayout groupZip;
    private Ui.Input etGit;
    private Ui.Input etBranch;
    private Ui.Input etZip;
    private Ui.Input etModule;
    private SwitchMaterial swToken;
    private SwitchMaterial swAll;
    private SwitchMaterial swCheck;
    private SwitchMaterial swTest;
    private SwitchMaterial swDebug;
    private SwitchMaterial swTool;
    private Ui.Input etDownload;
    private Ui.Input etOutDir;
    private Ui.Input etWork;
    private LinearLayout advanced;
    private MaterialButton btnAdvanced;
    private MaterialButton btnRun;
    private MaterialButton btnCancel;
    private MaterialButton btnResume;
    private JobPanel panel;
    private FilePicker picker;

    @Override
    protected String screenTitle() {
        return "Compilar mods";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        load();
        applySource();
    }

    @Override
    protected void onStart() {
        super.onStart();
        JobManager.add(this);
        onJobChanged(JobManager.current());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshWarnings();
    }

    @Override
    protected void onStop() {
        super.onStop();
        JobManager.remove(this);
        panel.stop();
        save();
    }

    private void buildUi() {
        content.addView(ui.hint("Compila mods .hmod do Pojarush (código em Rust/WebAssembly ou conteúdo) direto no Termux, "
                + "em segundo plano. O app instala o Rust, baixa a ferramenta cargo-horizon-mod, compila, verifica "
                + "(check) e roda os testes. O .hmod vai para Downloads. Para publicar no site de mods, envie esse arquivo na página Upload."));
        warnHolder = ui.column();
        content.addView(warnHolder);

        Ui.Card src = ui.card("1. Origem do mod",
                "Um repositório (por exemplo o dos exemplos do Pojarush) ou um ZIP do projeto do mod.");
        rgSource = ui.radioGroup();
        rgSource.addView(ui.radio("Link do repositório", ID_GIT));
        rgSource.addView(ui.radio("ZIP do projeto (escolher arquivo)", ID_ZIP));
        rgSource.setOnCheckedChangeListener((g, id) -> applySource());
        src.body.addView(rgSource);

        groupGit = ui.column();
        etGit = ui.input("Link do repositório", "Pode colar o link de uma pasta ou branch do GitHub.", MODS_REPO);
        etBranch = ui.input("Branch (opcional)", "Vazio = branch padrão.", "main");
        swToken = ui.toggle("Repositório privado: usar o token salvo em GitHub Actions", false);
        groupGit.addView(etGit.layout);
        groupGit.addView(etBranch.layout);
        groupGit.addView(swToken);
        src.body.addView(groupGit);

        groupZip = ui.column();
        picker = new FilePicker(this, (path, name) -> {
            etZip.set(path);
            etZip.layout.setError(null);
        });
        MaterialButton btnPick = ui.button("Escolher ZIP no celular");
        btnPick.setOnClickListener(v -> picker.pick("application/zip", "application/x-zip-compressed",
                "application/octet-stream"));
        groupZip.addView(btnPick);
        etZip = ui.input("ZIP escolhido (ou digite o nome)", "Também aceita só o nome do arquivo em Downloads.",
                "meu-mod-main.zip");
        groupZip.addView(etZip.layout);
        src.body.addView(groupZip);

        etModule = ui.input("Pasta do mod (opcional)",
                "Onde está o horizon-mod.toml dentro do projeto. Vazio = detecta sozinho se houver um só mod.",
                "examples/hello-command");
        src.body.addView(etModule.layout);
        content.addView(src.view);

        Ui.Card opt = ui.card("2. Opções", "O padrão serve para a maioria dos casos.");
        swCheck = ui.toggle("Rodar o check (o mesmo do registro, com teste de carga)", true);
        swTest = ui.toggle("Rodar os testes (tests/*.toml), se existirem", true);
        swAll = ui.toggle("Compilar todos os mods encontrados no projeto", false);
        swDebug = ui.toggle("Compilação sem otimização (mais rápida, arquivo maior)", false);
        opt.body.addView(swCheck);
        opt.body.addView(swTest);
        opt.body.addView(swAll);
        opt.body.addView(swDebug);
        content.addView(opt.view);

        Ui.Card adv = ui.card("Opções avançadas", "Só mexa aqui se o padrão não servir.");
        btnAdvanced = ui.outlined("Mostrar opções avançadas");
        advanced = ui.column();
        advanced.setVisibility(View.GONE);
        swTool = ui.toggle("Baixar a ferramenta cargo-horizon-mod de novo", false);
        etDownload = ui.input("Pasta dos arquivos", "Onde nomes simples de ZIP são procurados.",
                "/storage/emulated/0/Download");
        etOutDir = ui.input("Pasta de saída", "", "/storage/emulated/0/Download");
        etWork = ui.input("Pasta de trabalho no Termux", "", "$HOME/projects/tju-mods");
        advanced.addView(swTool);
        advanced.addView(etDownload.layout);
        advanced.addView(etOutDir.layout);
        advanced.addView(etWork.layout);
        btnAdvanced.setOnClickListener(v -> {
            boolean show = advanced.getVisibility() != View.VISIBLE;
            advanced.setVisibility(show ? View.VISIBLE : View.GONE);
            btnAdvanced.setText(show ? "Ocultar opções avançadas" : "Mostrar opções avançadas");
        });
        adv.body.addView(btnAdvanced);
        adv.body.addView(advanced);
        content.addView(adv.view);

        btnRun = ui.button("Compilar mod agora");
        btnRun.setOnClickListener(v -> start());
        btnCancel = ui.outlined("Cancelar");
        btnCancel.setVisibility(View.GONE);
        btnCancel.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle("Cancelar?")
                .setMessage("O processo será interrompido no Termux.")
                .setPositiveButton("Cancelar", (d, w) -> BuildService.cancel(this))
                .setNegativeButton("Continuar", null)
                .show());
        btnResume = ui.outlined("Retomar último trabalho");
        btnResume.setOnClickListener(v -> BuildService.attachLast(this, ""));
        content.addView(btnRun);
        content.addView(btnCancel);
        content.addView(btnResume);

        panel = new JobPanel(this, j -> JobManager.KIND_MOD.equals(j.kind), "Compilar de novo",
                new JobPanel.Host() {
                    @Override
                    public void onRunningChanged(boolean running) {
                        btnRun.setEnabled(!running);
                        btnResume.setEnabled(!running);
                        btnCancel.setVisibility(running ? View.VISIBLE : View.GONE);
                    }

                    @Override
                    public String sdkDir() {
                        return "";
                    }

                    @Override
                    public void runAgain() {
                        start();
                    }
                });
        content.addView(panel.view());
    }

    private void applySource() {
        boolean git = rgSource.getCheckedRadioButtonId() != ID_ZIP;
        groupGit.setVisibility(git ? View.VISIBLE : View.GONE);
        groupZip.setVisibility(git ? View.GONE : View.VISIBLE);
    }

    private ModRequest toRequest() {
        ModRequest r = new ModRequest();
        r.fromGit = rgSource.getCheckedRadioButtonId() != ID_ZIP;
        r.gitUrl = etGit.get();
        r.branch = etBranch.get();
        r.zipName = etZip.get();
        r.module = etModule.get();
        r.useToken = swToken.isChecked();
        r.check = swCheck.isChecked();
        r.test = swTest.isChecked();
        r.buildAll = swAll.isChecked();
        r.debug = swDebug.isChecked();
        r.refreshTool = swTool.isChecked();
        r.downloadDir = etDownload.get();
        r.outputDir = etOutDir.get();
        r.workDir = etWork.get();
        return r;
    }

    private void save() {
        ModRequest r = toRequest();
        String k = Prefs.KEY_MODS;
        Prefs.get(this).edit()
                .putBoolean(k + "_git", r.fromGit)
                .putString(k + "_url", r.gitUrl)
                .putString(k + "_branch", r.branch)
                .putString(k + "_zip", r.zipName)
                .putString(k + "_module", r.module)
                .putBoolean(k + "_token", r.useToken)
                .putBoolean(k + "_check", r.check)
                .putBoolean(k + "_test", r.test)
                .putBoolean(k + "_all", r.buildAll)
                .putBoolean(k + "_debug", r.debug)
                .putString(k + "_dl", r.downloadDir)
                .putString(k + "_out", r.outputDir)
                .putString(k + "_work", r.workDir)
                .apply();
    }

    private void load() {
        SharedPreferences p = Prefs.get(this);
        ModRequest d = new ModRequest();
        String k = Prefs.KEY_MODS;
        rgSource.check(p.getBoolean(k + "_git", true) ? ID_GIT : ID_ZIP);
        etGit.set(p.getString(k + "_url", MODS_REPO));
        etBranch.set(p.getString(k + "_branch", ""));
        etZip.set(p.getString(k + "_zip", ""));
        etModule.set(p.getString(k + "_module", ""));
        swToken.setChecked(p.getBoolean(k + "_token", false));
        swCheck.setChecked(p.getBoolean(k + "_check", true));
        swTest.setChecked(p.getBoolean(k + "_test", true));
        swAll.setChecked(p.getBoolean(k + "_all", false));
        swDebug.setChecked(p.getBoolean(k + "_debug", false));
        etDownload.set(p.getString(k + "_dl", d.downloadDir));
        etOutDir.set(p.getString(k + "_out", d.outputDir));
        etWork.set(p.getString(k + "_work", d.workDir));
    }

    private void refreshWarnings() {
        warnHolder.removeAllViews();
        String msg = null;
        if (!TermuxBridge.isInstalled(this)) {
            msg = "O Termux não está instalado. Instale a versão da F-Droid ou do GitHub.";
        } else if (!TermuxBridge.hasPermission(this)) {
            msg = "Falta liberar a permissão para este app executar comandos no Termux.";
        }
        if (msg == null) return;
        Ui.Card c = ui.card("Antes de compilar", msg);
        MaterialButton b = ui.button("Abrir Preparar Termux");
        b.setOnClickListener(v -> startActivity(new Intent(this, SetupActivity.class)));
        c.body.addView(b);
        warnHolder.addView(c.view);
    }

    private String loadBody() throws Exception {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(
                getAssets().open("tju_hmod.sh"), "UTF-8"))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            return sb.toString();
        }
    }

    private void start() {
        if (JobManager.isRunning()) {
            Toast.makeText(this, "Já existe um trabalho em andamento.", Toast.LENGTH_SHORT).show();
            return;
        }
        ModRequest r = toRequest();
        if (r.fromGit) {
            if (GitUrl.parse(r.gitUrl) == null) {
                etGit.layout.setError("Cole um link válido de repositório");
                return;
            }
            etGit.layout.setError(null);
            if (r.useToken && Prefs.token(this).isEmpty()) {
                etGit.layout.setError("Salve um token na tela GitHub Actions ou desmarque \"usar token\"");
                return;
            }
        } else if (r.zipName.trim().isEmpty()) {
            etZip.layout.setError("Escolha o ZIP com o botão ou informe o nome");
            return;
        }
        if (!TermuxBridge.isInstalled(this) || !TermuxBridge.hasPermission(this)) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Termux não está pronto")
                    .setMessage("Instale o Termux e conceda a permissão de executar comandos. A tela Preparar Termux guia cada passo.")
                    .setPositiveButton("Abrir Preparar Termux",
                            (d, w) -> startActivity(new Intent(this, SetupActivity.class)))
                    .setNegativeButton("Cancelar", null)
                    .show();
            return;
        }
        try {
            String id = "m" + System.currentTimeMillis();
            String script = ScriptBuilder.hmodScript(r, id, loadBody());
            String token = r.fromGit && r.useToken ? Prefs.token(this) : "";
            String title = r.fromGit ? GitUrl.parse(r.gitUrl).repo : r.zipName;
            if (title == null || title.isEmpty()) title = "mod";
            panel.reset();
            save();
            BuildService.startJob(this, id, title, script, token, JobManager.KIND_MOD, "");
            Toast.makeText(this, "Enviado ao Termux. Você pode sair do app.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Erro: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onJobChanged(JobManager.Job job) {
        panel.onJobChanged(job);
    }
}
