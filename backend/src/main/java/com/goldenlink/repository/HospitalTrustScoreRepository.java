package com.goldenlink.repository;

import com.goldenlink.model.HospitalTrustScore;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface HospitalTrustScoreRepository extends JpaRepository<HospitalTrustScore, String> {
    List<HospitalTrustScore> findAllByOrderByTrustScoreDesc();
}
