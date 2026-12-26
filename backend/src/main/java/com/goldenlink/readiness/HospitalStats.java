package com.goldenlink.readiness;

import java.util.List;

/** Readiness evidence for one hospital in the current time band. */
public record HospitalStats(String hospitalId, String capability, String band, double alpha, double beta,
                            double pAccept, double ci05, double ci95, double pCap, double pReady,
                            double medianResponseS, double noResponseRate, double bandRequests, double nEff,
                            String confidence, double declaredAgeMin, boolean reconfirmCt, List<String> missingCaps) {
}
