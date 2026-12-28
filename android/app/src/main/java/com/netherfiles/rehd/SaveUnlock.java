package com.netherfiles.rehd;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Save completo / desbloqueio de episodios e Raid (frente save,
 * linha beta 0.15.x). NAO edita bytes do save: o formato interno do
 * savedata.dat (MT Framework) tem criptografia/checksum proprios
 * (editores de save da comunidade trazem decrypter + checksum fixer),
 * entao a rota segura e TRANSPLANTE de um save completo legitimo
 * (ex.: o do Xbox 360 desbloqueado do professor), sempre com backup
 * datado do save atual e restauracao em um toque.
 *
 * Layout que o runtime enumera (content_manager.cpp):
 *   rehd-data/B13EBABEBABEBABE/43430841/00000001/savedata.dat/
 *       savedata.dat            (arquivo que o jogo abre)
 *   rehd-data/B13EBABEBABEBABE/43430841/Headers/00000001/
 *       savedata.dat.header
 *   rehd-data/43430841/profile/User/   (perfil; so backup/export)
 *
 * Candidato a save completo, colocado pelo usuario em
 * /sdcard/REHDRemaster/save-completo/ , uma destas formas:
 *   a) container STFS de save do Xbox 360 (content type 0x00000001,
 *      Title ID 43430841), qualquer nome de arquivo;
 *   b) savedata.dat solto (arquivo interno ja extraido);
 *   c) arvore copiada contendo 00000001/savedata.dat/savedata.dat
 *      (ou Headers/00000001/savedata.dat.header junto).
 *
 * Nada aqui apaga o save atual sem antes copiar o backup datado
 * para rehd-save-backups/<timestamp>-<motivo>/ e conferir a copia
 * (contagem + SHA-256 no MANIFEST.txt). A troca e feita por rename
 * de diretorio (stage -> troca -> limpa), nunca sobrescrevendo o
 * arquivo vivo no lugar.
 */
final class SaveUnlock {
    /** Atras de flag: desligar some com os botoes, zero efeito. */
    static final boolean ENABLED = true;

    static final String CANDIDATE_DIR = "save-completo";
    static final String BACKUP_DIR = "rehd-save-backups";
    private static final String SAVE_REL =
            "rehd-data/B13EBABEBABEBABE/43430841/00000001";
    private static final String HEADER_REL =
            "rehd-data/B13EBABEBABEBABE/43430841/Headers/00000001";
    private static final String PROFILE_REL =
            "rehd-data/43430841/profile/User";
    private static final String PACKAGE_NAME = "savedata.dat";
    private static final int CONTENT_TYPE_SAVE = 0x00000001;
    private static final long XUID = 0xB13EBABEBABEBABEL;

    private SaveUnlock() {
    }

    /** Mensagens viram toast: mesmo idioma do launcher. */
    private static String t(String pt, String en, String es) {
        return MainActivity.t(pt, en, es);
    }

    static final class Result {
        final String message;
        final File backupDir;

        Result(String message, File backupDir) {
            this.message = message;
            this.backupDir = backupDir;
        }
    }

    private static String stamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US)
                .format(new Date());
    }

    // ------------------------------------------------------------ export

    /**
     * Copia save+header+perfil para save-export-<timestamp>/ com
     * MANIFEST.txt (caminho, tamanho, SHA-256). E o pacote pequeno
     * que o professor manda pra analise do formato.
     */
    static Result exportSave(File gameDir) throws IOException {
        File out = new File(gameDir, "save-export-" + stamp());
        int files = copySaveTrees(gameDir, out);
        if (files == 0) {
            deleteRecursively(out);
            throw new IOException(t("nenhum save encontrado pra exportar", "no save found to export", "ninguna partida encontrada para exportar"));
        }
        writeManifest(out);
        Diag.log("save export ok files=" + files + " dir=" + out.getName());
        return new Result(t("Save exportado pra pasta ",
                "Save exported to folder ",
                "Partida exportada a la carpeta ") + out.getName()
                + " (" + files + t(" arquivos). Manda essa pasta "
                + "pra análise do save completo.",
                " files). Send that folder for complete-save "
                + "analysis.",
                " archivos). Envía esa carpeta para análisis de "
                + "la partida completa."), out);
    }

    // ------------------------------------------------------------ backup

    /** Backup datado conferido; devolve a pasta do backup. */
    static File backupCurrent(File gameDir, String reason)
            throws IOException {
        File out = new File(new File(gameDir, BACKUP_DIR),
                stamp() + "-" + reason);
        int files = copySaveTrees(gameDir, out);
        writeManifest(out);
        // Conferencia: todo arquivo do manifest existe com o tamanho.
        verifyManifest(out);
        Diag.log("save backup ok files=" + files + " dir=" + out.getPath());
        return out;
    }

    private static int copySaveTrees(File gameDir, File outRoot)
            throws IOException {
        int files = 0;
        for (String rel : new String[]{SAVE_REL, HEADER_REL, PROFILE_REL}) {
            File src = new File(gameDir, rel);
            if (src.exists()) {
                files += copyRecursively(src, new File(outRoot, rel));
            }
        }
        return files;
    }

    // ------------------------------------------------------------ install

    /**
     * Instala o save completo de save-completo/ com backup previo.
     * Valida o candidato num stage temporario ANTES de tocar no
     * save vivo; qualquer falha deixa o save atual intacto.
     */
    static Result installCompleteSave(File gameDir) throws IOException {
        File candidateDir = new File(gameDir, CANDIDATE_DIR);
        if (!candidateDir.isDirectory()) {
            throw new IOException(t("pasta ", "folder ", "carpeta ")
                    + CANDIDATE_DIR + t(" não existe. Crie ",
                    " does not exist. Create ",
                    " no existe. Crea ") + CANDIDATE_DIR
                    + t("/ dentro de ", "/ inside ", "/ dentro de ")
                    + gameDir.getPath() + t(" e coloque o save "
                    + "completo do Xbox 360 (container) ou o "
                    + "savedata.dat solto. Ou use Selecionar save "
                    + "pra importar.",
                    " and put the complete Xbox 360 save "
                    + "(container) or the loose savedata.dat there. "
                    + "Or use Select save to import.",
                    " y pon la partida completa de Xbox 360 "
                    + "(contenedor) o el savedata.dat suelto. O usa "
                    + "Seleccionar partida para importar."));
        }
        return installFromCandidate(gameDir, candidateDir,
                "antes-desbloqueio", t("Save completo instalado "
                + "(episódios/Raid liberados pelo save).",
                "Complete save installed (episodes/Raid unlocked "
                + "by the save).",
                "Partida completa instalada (episodios/Raid "
                + "desbloqueados por la partida)."));
    }

    /**
     * beta0.15.2: importa o save escolhido no seletor do Android
     * (ACTION_OPEN_DOCUMENT). Aceita container STFS de save do 360,
     * savedata.dat solto ou .zip (ex.: a pasta de Exportar save
     * zipada, com ou sem o prefixo rehd-data/...). Mesmo caminho do
     * desbloqueio: valida em stage e faz backup datado ANTES de
     * trocar; qualquer falha deixa o save atual intacto.
     */
    static Result installPickedSave(File gameDir, File picked)
            throws IOException {
        if (picked == null || !picked.isFile() || picked.length() == 0) {
            throw new IOException(t("arquivo de save vazio ou "
                    + "ilegível; save atual não foi tocado",
                    "empty or unreadable save file; current save "
                    + "was not touched",
                    "archivo de partida vacío o ilegible; la "
                    + "partida actual no fue tocada"));
        }
        File importDir = new File(gameDir, ".save-import-" + stamp());
        try {
            File candidate = new File(importDir, "candidato");
            if (!candidate.mkdirs() && !candidate.isDirectory()) {
                throw new IOException(t("não consegui criar área "
                        + "de importação",
                        "could not create the import area",
                        "no pude crear el área de importación"));
            }
            if (isZip(picked)) {
                unzipSave(picked, candidate);
            } else {
                copyFile(picked, new File(candidate, picked.getName()));
            }
            File root = findCandidateRoot(candidate);
            Diag.log("save import picked=" + picked.getName()
                    + " bytes=" + picked.length());
            return installFromCandidate(gameDir, root,
                    "antes-importar-save", t("Save importado de ",
                    "Save imported from ",
                    "Partida importada de ") + picked.getName()
                    + ".");
        } finally {
            deleteRecursively(importDir);
        }
    }

    private static boolean isZip(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            return in.read() == 'P' && in.read() == 'K';
        }
    }

    /** Descompacta com trava anti zip-slip e teto de tamanho. */
    private static void unzipSave(File zip, File dstRoot)
            throws IOException {
        String rootPath = dstRoot.getCanonicalPath();
        long total = 0;
        int entries = 0;
        try (ZipInputStream in = new ZipInputStream(
                new BufferedInputStream(new FileInputStream(zip)))) {
            ZipEntry entry;
            byte[] buf = new byte[64 * 1024];
            while ((entry = in.getNextEntry()) != null) {
                if (++entries > 4096) {
                    throw new IOException(t("zip com arquivos demais", "zip with too many files", "zip con demasiados archivos"));
                }
                File dst = new File(dstRoot, entry.getName());
                if (!dst.getCanonicalPath().startsWith(rootPath)) {
                    throw new IOException(t("zip com caminho "
                            + "inválido: ", "zip with invalid path: ",
                            "zip con ruta inválida: ")
                            + entry.getName());
                }
                if (entry.isDirectory()) {
                    continue;
                }
                File parent = dst.getParentFile();
                if (parent != null && !parent.isDirectory()
                        && !parent.mkdirs()) {
                    throw new IOException(t("não consegui criar ", "could not create ", "no pude crear ") + parent);
                }
                try (OutputStream out = new BufferedOutputStream(
                        new FileOutputStream(dst))) {
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        total += n;
                        if (total > 512L * 1024 * 1024) {
                            throw new IOException(t("save zipado "
                                    + "grande demais (limite 512 MB)",
                                    "zipped save too large (512 MB "
                                    + "limit)",
                                    "partida en zip demasiado grande "
                                    + "(límite 512 MB)"));
                        }
                        out.write(buf, 0, n);
                    }
                }
            }
        }
        if (entries == 0) {
            throw new IOException(t("zip vazio; save atual não foi tocado", "empty zip; current save was not touched", "zip vacío; la partida actual no fue tocada"));
        }
    }

    /**
     * Acha a raiz do candidato dentro do importado: arvore
     * .../00000001/savedata.dat/ (com ou sem rehd-data/ na frente,
     * como sai do Exportar save) vira a pasta-mae do 00000001;
     * senao a propria pasta (savedata.dat solto ou container STFS).
     */
    private static File findCandidateRoot(File candidate) {
        File tree = findTreePackage(candidate);
        if (tree != null) {
            // tree = .../00000001/savedata.dat
            File root = tree.getParentFile().getParentFile();
            if (root != null) {
                return root;
            }
        }
        return candidate;
    }

    private static File findTreePackage(File root) {
        File[] children = root.listFiles();
        if (children == null) {
            return null;
        }
        for (File child : children) {
            if (!child.isDirectory()) {
                continue;
            }
            if (child.getName().equals("00000001")) {
                File pkg = new File(child, PACKAGE_NAME);
                if (pkg.isDirectory()
                        && new File(pkg, PACKAGE_NAME).isFile()) {
                    return pkg;
                }
            }
            File found = findTreePackage(child);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /**
     * Instala o candidato com backup previo. Valida num stage
     * temporario ANTES de tocar no save vivo.
     */
    private static Result installFromCandidate(File gameDir,
            File candidateDir, String backupReason, String okLabel)
            throws IOException {
        File stage = new File(gameDir, ".save-stage-" + stamp());
        try {
            File stagedPackage = stageCandidate(candidateDir, stage);
            File inner = new File(stagedPackage, PACKAGE_NAME);
            if (!inner.isFile() || inner.length() == 0) {
                throw new IOException(t("candidato sem ",
                        "candidate without ", "candidato sin ")
                        + PACKAGE_NAME + t(" válido dentro; save "
                        + "atual não foi tocado",
                        " valid inside; current save was not "
                        + "touched",
                        " válido dentro; la partida actual no fue "
                        + "tocada"));
            }
            // Header sempre nosso e consistente (type=1, xuid do
            // perfil fake, license=1), preparado no stage ANTES da
            // troca: o header que vem junto do candidato pode trazer
            // xuid de outro perfil do 360 e nao casar com a pasta
            // B13EBABEBABEBABE que o runtime enumera aqui.
            File stagedHeader = new File(stage, "save.header");
            writeSaveHeader(stagedHeader);
            File backup = backupCurrent(gameDir, backupReason);
            File saveRoot = new File(gameDir, SAVE_REL);
            File targetPackage = new File(saveRoot, PACKAGE_NAME);
            swapDirectory(stagedPackage, targetPackage);
            File header = new File(new File(gameDir, HEADER_REL),
                    PACKAGE_NAME + ".header");
            copyFile(stagedHeader, header);
            Diag.log("save instalado bytes=" + inner.length()
                    + " backup=" + backup.getName());
            return new Result(okLabel + t(" Backup do anterior em ",
                    " Backup of the previous one in ",
                    " Copia del anterior en ")
                    + BACKUP_DIR + "/" + backup.getName()
                    + t(". Se algo estranhar, use Restaurar backup.",
                        ". If anything looks wrong, use Restore "
                        + "backup.",
                        ". Si algo se ve raro, usa Restaurar copia."),
                    backup);
        } finally {
            deleteRecursively(stage);
        }
    }

    /**
     * Monta stage/savedata.dat/ (pacote) a partir do candidato e
     * devolve essa pasta. Formas aceitas: STFS type=1, savedata.dat
     * solto, ou arvore com 00000001/savedata.dat/.
     */
    private static File stageCandidate(File candidateDir, File stage)
            throws IOException {
        File stagedPackage = new File(stage, PACKAGE_NAME);
        // c) arvore copiada
        File treePackage = new File(candidateDir,
                "00000001/" + PACKAGE_NAME);
        if (treePackage.isDirectory()) {
            copyRecursively(treePackage, stagedPackage);
            File treeHeader = new File(candidateDir,
                    "Headers/00000001/" + PACKAGE_NAME + ".header");
            if (treeHeader.isFile()) {
                copyFile(treeHeader, new File(stage,
                        "Headers/00000001/" + PACKAGE_NAME + ".header"));
            }
            return stagedPackage;
        }
        File[] files = candidateDir.listFiles();
        if (files == null) {
            throw new IOException(t("pasta ", "folder ", "carpeta ") + CANDIDATE_DIR + t(" vazia", " empty", " vacía"));
        }
        Arrays.sort(files, Comparator.comparing(File::getName));
        for (File file : files) {
            if (!file.isFile()) {
                continue;
            }
            int contentType = StfsExtractor.rehdContentType(file);
            if (contentType != -1 && contentType != CONTENT_TYPE_SAVE) {
                // Erro comum e facil de explicar: escolher o pacote
                // de um episodio/DLC achando que e o save.
                throw new IOException(t("isso é um episódio/DLC "
                        + "do jogo, não um save. Escolha o save do "
                        + "Xbox 360 ou o savedata.dat. Save atual não "
                        + "foi tocado.",
                        "that is a game episode/DLC, not a save. "
                        + "Pick the Xbox 360 save or the "
                        + "savedata.dat. Current save was not "
                        + "touched.",
                        "eso es un episodio/DLC del juego, no una "
                        + "partida. Elige la partida de Xbox 360 o el "
                        + "savedata.dat. La partida actual no fue "
                        + "tocada."));
            }
            // a) container STFS de save do 360
            if (contentType == CONTENT_TYPE_SAVE) {
                Diag.log("save candidato STFS: " + file.getName()
                        + " (" + StfsExtractor.displayName(file) + ")");
                StfsExtractor.extractGameFiles(file, stagedPackage, null);
                if (new File(stagedPackage, PACKAGE_NAME).isFile()) {
                    return stagedPackage;
                }
                // Container com subpasta: procura o savedata.dat.
                File found = findFile(stagedPackage, PACKAGE_NAME);
                if (found != null) {
                    File flat = new File(stage, "flat");
                    copyRecursively(found.getParentFile(), flat);
                    deleteRecursively(stagedPackage);
                    if (!flat.renameTo(stagedPackage)) {
                        throw new IOException(t("falha ao montar stage", "failed to build the stage", "fallo al montar el stage"));
                    }
                    return stagedPackage;
                }
                throw new IOException(t("container de save sem ",
                        "save container without ",
                        "contenedor de partida sin ") + PACKAGE_NAME
                        + t(" dentro", " inside", " dentro"));
            }
            // b) savedata.dat solto
            if (file.getName().equalsIgnoreCase(PACKAGE_NAME)) {
                if (!stagedPackage.mkdirs() && !stagedPackage.isDirectory()) {
                    throw new IOException(t("não consegui criar stage", "could not create the stage", "no pude crear el stage"));
                }
                copyFile(file, new File(stagedPackage, PACKAGE_NAME));
                return stagedPackage;
            }
        }
        // Importado via seletor pode vir aninhado (zip do export):
        // procura savedata.dat solto ou container em qualquer nivel.
        File loose = findFile(candidateDir, PACKAGE_NAME);
        if (loose != null && loose.isFile() && loose.length() > 0) {
            if (!stagedPackage.mkdirs() && !stagedPackage.isDirectory()) {
                throw new IOException(t("não consegui criar stage", "could not create the stage", "no pude crear el stage"));
            }
            copyFile(loose, new File(stagedPackage, PACKAGE_NAME));
            return stagedPackage;
        }
        throw new IOException(t("nada reconhecido no save "
                + "escolhido: esperado container de save do Xbox "
                + "360, ", "nothing recognized in the chosen save: "
                + "expected an Xbox 360 save container, ",
                "nada reconocido en la partida elegida: se "
                + "esperaba un contenedor de partida de Xbox 360, ")
                + PACKAGE_NAME + t(" solto ou zip do export. Save "
                + "atual não foi tocado.",
                " loose or an export zip. Current save was not "
                + "touched.",
                " suelto o un zip del export. La partida actual "
                + "no fue tocada."));
    }

    // ------------------------------------------------------------ restore

    /** Restaura o backup datado mais recente (com backup do atual). */
    static Result restoreLatestBackup(File gameDir) throws IOException {
        File backups = new File(gameDir, BACKUP_DIR);
        File[] dirs = backups.listFiles(File::isDirectory);
        if (dirs == null || dirs.length == 0) {
            throw new IOException(t("nenhum backup em ", "no backup in ", "ninguna copia en ") + BACKUP_DIR + "/");
        }
        Arrays.sort(dirs, Comparator.comparing(File::getName));
        // Backup vazio (ex.: importar/apagar sem save anterior) nao
        // pode virar o "mais recente" e apagar o save vivo ao
        // restaurar: so conta backup que tem o savedata.dat dentro.
        File latest = null;
        for (int i = dirs.length - 1; i >= 0; i--) {
            if (backupHasSave(dirs[i])) {
                latest = dirs[i];
                break;
            }
        }
        if (latest == null) {
            throw new IOException(t("nenhum backup com save "
                    + "dentro em ", "no backup with a save inside in ",
                    "ninguna copia con partida dentro en ")
                    + BACKUP_DIR + "/");
        }
        verifyManifest(latest);
        File safety = backupCurrent(gameDir, "antes-restaurar");
        for (String rel : new String[]{SAVE_REL, HEADER_REL, PROFILE_REL}) {
            File src = new File(latest, rel);
            File dst = new File(gameDir, rel);
            if (src.exists()) {
                swapDirectory(src, dst);
            } else if (dst.exists()) {
                // Restaurar de verdade: o que nao existia no backup
                // nao fica sobrando misturado com o save restaurado.
                // O estado atual ja ganhou o backup "antes-restaurar".
                deleteRecursively(dst);
            }
        }
        Diag.log("save restaurado de " + latest.getName()
                + " safety=" + safety.getName());
        return new Result(t("Save restaurado do backup ",
                "Save restored from backup ",
                "Partida restaurada de la copia ") + latest.getName()
                + t(". O estado anterior ficou em ",
                    ". The previous state is in ",
                    ". El estado anterior quedó en ")
                + BACKUP_DIR + "/" + safety.getName() + ".", safety);
    }

    private static boolean backupHasSave(File backupDir) {
        return new File(backupDir, SAVE_REL + "/" + PACKAGE_NAME + "/"
                + PACKAGE_NAME).isFile();
    }

    static boolean hasBackup(File gameDir) {
        File[] dirs = new File(gameDir, BACKUP_DIR)
                .listFiles(File::isDirectory);
        if (dirs == null) {
            return false;
        }
        for (File dir : dirs) {
            if (backupHasSave(dir)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------ helpers

    /** Troca diretorio por rename, sem janela sem save. */
    private static void swapDirectory(File staged, File target)
            throws IOException {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException(t("não consegui criar ", "could not create ", "no pude crear ") + parent);
        }
        File incoming = new File(parent,
                target.getName() + ".incoming-" + stamp());
        copyRecursively(staged, incoming);
        File old = new File(parent, target.getName() + ".old-" + stamp());
        boolean hadOld = target.exists();
        if (hadOld && !target.renameTo(old)) {
            deleteRecursively(incoming);
            throw new IOException(t("não consegui afastar ", "could not move aside ", "no pude apartar ") + target);
        }
        if (!incoming.renameTo(target)) {
            if (hadOld) {
                //noinspection ResultOfMethodCallIgnored
                old.renameTo(target);
            }
            throw new IOException(t("não consegui instalar ", "could not install ", "no pude instalar ") + target);
        }
        deleteRecursively(old);
    }

    private static void writeSaveHeader(File header) throws IOException {
        byte[] data = new byte[0x148 + 4];
        putU32be(data, 0, 1);                    // device_id = HDD
        putU32be(data, 4, CONTENT_TYPE_SAVE);    // content_type
        String display = PACKAGE_NAME;
        for (int i = 0; i < display.length(); i++) {
            data[8 + i * 2] = (byte) (display.charAt(i) >> 8);
            data[8 + i * 2 + 1] = (byte) display.charAt(i);
        }
        byte[] name = PACKAGE_NAME.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(name, 0, data, 264, name.length);
        putU64be(data, 312, XUID);
        putU32be(data, 320, StfsExtractor.REHD_TITLE_ID);
        data[0x148] = 1; // license mask, native order
        File parent = header.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException(t("não consegui criar ", "could not create ", "no pude crear ") + parent);
        }
        File tmp = new File(header.getPath() + ".part");
        try (OutputStream out = new BufferedOutputStream(
                new FileOutputStream(tmp))) {
            out.write(data);
        }
        if (header.exists() && !header.delete()) {
            throw new IOException(t("não consegui substituir header", "could not replace the header", "no pude reemplazar el header"));
        }
        if (!tmp.renameTo(header)) {
            throw new IOException(t("não consegui finalizar header", "could not finish the header", "no pude finalizar el header"));
        }
    }

    private static void putU32be(byte[] b, int off, int v) {
        b[off] = (byte) (v >> 24);
        b[off + 1] = (byte) (v >> 16);
        b[off + 2] = (byte) (v >> 8);
        b[off + 3] = (byte) v;
    }

    private static void putU64be(byte[] b, int off, long v) {
        for (int i = 0; i < 8; i++) {
            b[off + i] = (byte) (v >> (56 - i * 8));
        }
    }

    private static int copyRecursively(File src, File dst)
            throws IOException {
        if (src.isDirectory()) {
            if (!dst.isDirectory() && !dst.mkdirs()) {
                throw new IOException(t("não consegui criar ", "could not create ", "no pude crear ") + dst);
            }
            int files = 0;
            File[] children = src.listFiles();
            if (children != null) {
                Arrays.sort(children, Comparator.comparing(File::getName));
                for (File child : children) {
                    files += copyRecursively(child,
                            new File(dst, child.getName()));
                }
            }
            return files;
        }
        copyFile(src, dst);
        return 1;
    }

    private static void copyFile(File src, File dst) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException(t("não consegui criar ", "could not create ", "no pude crear ") + parent);
        }
        File tmp = new File(dst.getPath() + ".part");
        try (InputStream in = new BufferedInputStream(
                new FileInputStream(src));
             OutputStream out = new BufferedOutputStream(
                     new FileOutputStream(tmp))) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
        if (dst.exists() && !dst.delete()) {
            throw new IOException(t("não consegui substituir ", "could not replace ", "no pude reemplazar ") + dst);
        }
        if (!tmp.renameTo(dst)) {
            throw new IOException(t("não consegui finalizar ", "could not finish ", "no pude finalizar ") + dst);
        }
        if (dst.length() != src.length()) {
            throw new IOException(t("cópia truncada: ", "truncated copy: ", "copia truncada: ") + dst);
        }
    }

    private static File findFile(File root, String name) {
        File[] children = root.listFiles();
        if (children == null) {
            return null;
        }
        for (File child : children) {
            if (child.isFile() && child.getName().equalsIgnoreCase(name)) {
                return child;
            }
            if (child.isDirectory()) {
                File found = findFile(child, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void writeManifest(File root) throws IOException {
        List<File> files = new ArrayList<>();
        collectFiles(root, files);
        StringBuilder text = new StringBuilder();
        text.append("# RE HD Remaster save manifest\n");
        for (File file : files) {
            if (file.getName().equals("MANIFEST.txt")) {
                continue;
            }
            String rel = root.toPath().relativize(file.toPath()).toString();
            text.append(sha256(file)).append("  ")
                    .append(file.length()).append("  ")
                    .append(rel).append('\n');
        }
        try (OutputStream out = new FileOutputStream(
                new File(root, "MANIFEST.txt"))) {
            out.write(text.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void verifyManifest(File root) throws IOException {
        File manifest = new File(root, "MANIFEST.txt");
        if (!manifest.isFile()) {
            return; // backup antigo sem manifest: nao bloqueia
        }
        String text = new String(readAll(manifest), StandardCharsets.UTF_8);
        for (String line : text.split("\n")) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("  ", 3);
            if (parts.length != 3) {
                throw new IOException(t("MANIFEST inválido em ", "invalid MANIFEST in ", "MANIFEST inválido en ") + root);
            }
            File file = new File(root, parts[2]);
            long size = Long.parseLong(parts[1]);
            if (!file.isFile() || file.length() != size
                    || !sha256(file).equals(parts[0])) {
                throw new IOException(t("backup não confere: ", "backup does not match: ", "la copia no coincide: ") + parts[2]);
            }
        }
    }

    private static byte[] readAll(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            java.io.ByteArrayOutputStream out =
                    new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static void collectFiles(File root, List<File> out) {
        File[] children = root.listFiles();
        if (children == null) {
            return;
        }
        Arrays.sort(children, Comparator.comparing(File::getName));
        for (File child : children) {
            if (child.isDirectory()) {
                collectFiles(child, out);
            } else {
                out.add(child);
            }
        }
    }

    private static String sha256(File file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new BufferedInputStream(
                    new FileInputStream(file))) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    digest.update(buf, 0, n);
                }
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) {
                hex.append(String.format(Locale.US, "%02x", b));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    private static int deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return 0;
        }
        int count = 0;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                count += deleteRecursively(child);
            }
        }
        if (file.delete()) {
            count++;
        }
        return count;
    }
}
