package br.app.eschatia;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MemoryStore {
    static final String DIRECTORY = "memorias";
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N}’'-]*");
    private static final DateTimeFormatter NAME_TIME =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT);
    private final File directory;

    MemoryStore(File files) {
        directory = new File(files, DIRECTORY);
    }

    void save(String text, String untitled, String createdFormat) throws IOException {
        String title = title(text, untitled);
        String slug = Normalizer.normalize(title, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (slug.isEmpty()) slug = "memoria";

        OffsetDateTime now = OffsetDateTime.now();
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Could not create " + directory);
        }

        String created = String.format(Locale.ROOT, createdFormat,
                now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        File destination = new File(directory,
                now.format(NAME_TIME) + "-" + slug + "-" + UUID.randomUUID() + ".md");
        File pending = File.createTempFile("memoria-", ".tmp", directory);
        try {
            try (FileOutputStream output = new FileOutputStream(pending)) {
                output.write(("# " + title + "\n\n" + created + "\n\n" + text)
                        .getBytes(StandardCharsets.UTF_8));
                output.getFD().sync();
            }
            Files.move(pending.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } finally {
            pending.delete();
        }
    }

    List<Entry> list() {
        List<Entry> entries = new ArrayList<>();
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".md"));
        if (files == null) return entries;
        for (File file : files) {
            try (java.io.BufferedReader reader = Files.newBufferedReader(file.toPath())) {
                String heading = reader.readLine();
                reader.readLine();
                String date = reader.readLine();
                // Both legacy and localized headers end in the original ISO timestamp.
                int timestamp = date == null ? -1 : date.lastIndexOf(' ');
                if (heading != null && heading.startsWith("# ") && timestamp >= 0) {
                    entries.add(new Entry(file, heading.substring(2),
                            OffsetDateTime.parse(date.substring(timestamp + 1))));
                }
            } catch (IOException | java.time.DateTimeException ignored) {
                // Um arquivo inválido não impede a consulta das outras memórias.
            }
        }
        entries.sort(Comparator.comparing((Entry entry) -> entry.created.toInstant()).reversed());
        return entries;
    }

    private static String title(String text, String untitled) {
        Matcher words = WORD.matcher(text);
        StringBuilder title = new StringBuilder();
        for (int count = 0; count < 6 && words.find(); count++) {
            if (title.length() > 0) title.append(' ');
            title.append(words.group());
            if (title.length() >= 54) {
                return title.substring(0, title.offsetByCodePoints(0,
                        Math.min(54, title.codePointCount(0, title.length())))).trim();
            }
        }
        return title.length() == 0 ? untitled : title.toString();
    }

    static final class Entry {
        final File file;
        final String title;
        final OffsetDateTime created;

        Entry(File file, String title, OffsetDateTime created) {
            this.file = file;
            this.title = title;
            this.created = created;
        }

        String body() throws IOException {
            String markdown = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            int start = markdown.indexOf("\n\n", markdown.indexOf("\n\n") + 2);
            return markdown.substring(start + 2);
        }
    }
}
