package com.wanderstest3.termuxjavautils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.wanderstest3.termuxjavautils.build.Diagnosis;
import com.wanderstest3.termuxjavautils.build.DiagnosisEngine;
import com.wanderstest3.termuxjavautils.build.ModRequest;
import com.wanderstest3.termuxjavautils.build.ScriptBuilder;
import java.util.List;
import org.junit.Test;

public class ModBuildTest {

    private static Diagnosis find(List<Diagnosis> l, String code) {
        for (Diagnosis d : l) if (d.code.equals(code)) return d;
        return null;
    }

    @Test
    public void scriptHeaderFromGitLinkAndBranch() {
        ModRequest r = new ModRequest();
        r.gitUrl = "https://github.com/WandersTest3/Pojarush_Test3-Mods/tree/dev/examples";
        r.module = "examples/hello-command";
        r.debug = true;
        String s = ScriptBuilder.hmodScript(r, "m1", "echo body\n");
        assertTrue(s.contains("SRC_MODE='git'"));
        assertTrue(s.contains("GIT_URL='https://github.com/WandersTest3/Pojarush_Test3-Mods'"));
        assertTrue(s.contains("GIT_BRANCH='dev'"));
        assertTrue(s.contains("MODULE='examples/hello-command'"));
        assertTrue(s.contains("HM_DEBUG='1'"));
        assertTrue(s.contains("HM_CHECK='1'"));
        assertTrue(s.endsWith("echo body\n"));
    }

    @Test
    public void scriptHeaderFromZip() {
        ModRequest r = new ModRequest();
        r.fromGit = false;
        r.zipName = "/storage/emulated/0/Download/TermuxJavaUtils/meu mod.zip";
        String s = ScriptBuilder.hmodScript(r, "m2", "");
        assertTrue(s.contains("SRC_MODE='zip'"));
        assertTrue(s.contains("ZIP_NAME='/storage/emulated/0/Download/TermuxJavaUtils/meu mod.zip'"));
    }

    @Test
    public void modDiagnoses() {
        DiagnosisEngine e = new DiagnosisEngine(null);
        assertEquals(Diagnosis.Severity.ERROR,
                find(e.analyze("##TJU_FAIL## HMOD_MODULE_REQUIRED 4\n", true), "HMOD_MODULE_REQUIRED").severity);
        assertTrue(find(e.analyze("##TJU_FAIL## HMOD_NO_MANIFEST x\n", true), "HMOD_NO_MANIFEST") != null);
        assertTrue(find(e.analyze("##TJU_FAIL## WASM_TARGET_MISSING\n", true), "WASM_TARGET_MISSING").hasFix());
        assertEquals(Diagnosis.Severity.WARNING,
                find(e.analyze("##TJU_WARN## HMOD_TEST_FAILED a\n##TJU_DONE## ok\n", false), "HMOD_TEST_FAILED").severity);
    }
}
