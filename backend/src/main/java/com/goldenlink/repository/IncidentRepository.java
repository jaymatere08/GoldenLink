package com.goldenlink.repository;

import com.goldenlink.model.Incident;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface IncidentRepository extends JpaRepository<Incident, String> {
    List<Incident> findAllByOrderByCreatedAtDesc();
}
