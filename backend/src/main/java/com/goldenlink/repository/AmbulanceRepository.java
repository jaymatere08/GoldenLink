package com.goldenlink.repository;

import com.goldenlink.model.Ambulance;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmbulanceRepository extends JpaRepository<Ambulance, String> {
}
