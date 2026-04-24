package com.tomapan.loader;

import com.tomapan.model.ValidWord;
import com.tomapan.repository.ValidWordRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

@Component
public class DataLoader implements CommandLineRunner {

    private final ValidWordRepository repository;

    public DataLoader(ValidWordRepository repository) {
        this.repository = repository;
    }

    @Override
    public void run(String... args) throws Exception {
        // Încărcăm datele doar dacă baza de date este goală
        if (repository.count() == 0) {
            System.out.println("⏳ Se încarcă dicționarul (format coloane/tabel)...");

            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(new ClassPathResource("words.csv").getInputStream(), StandardCharsets.UTF_8))) {

                // 1. CITIM HEADER-UL (Prima linie: TARI, ORASE, etc.)
                String headerLine = br.readLine();
                if (headerLine == null) return;

                String[] categories = headerLine.split(",");
                // Curățăm spațiile
                for (int i = 0; i < categories.length; i++) {
                    categories[i] = categories[i].trim().toUpperCase();
                }

                // 2. CITIM RÂNDURILE DE DATE
                String line;
                while ((line = br.readLine()) != null) {
                    // split(",", -1) Ne asigură că citim și celulele goale
                    String[] columns = line.split(",", -1);

                    // Parcurgem fiecare coloană de pe rândul curent
                    for (int i = 0; i < columns.length; i++) {

                        // Verificăm să nu avem mai multe coloane decât categorii
                        if (i < categories.length) {
                            String word = columns[i].trim().toUpperCase();

                            // Dacă celula nu e goală, o salvăm
                            if (!word.isEmpty()) {
                                // Salvăm: Categoria de la indexul i, Cuvântul de la indexul i
                                repository.save(new ValidWord(null, categories[i], word));
                            }
                        }
                    }
                }

            } catch (Exception e) {
                System.err.println("❌ Eroare la citirea CSV: " + e.getMessage());
                e.printStackTrace();
            }

            System.out.println("✅ Dicționar încărcat! Total cuvinte: " + repository.count());
        }
    }
}