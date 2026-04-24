package com.tomapan.repository;

import com.tomapan.model.ValidWord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ValidWordRepository extends JpaRepository<ValidWord, Long> {
    boolean existsByCategoryAndWordIgnoreCase(String category, String word);
}