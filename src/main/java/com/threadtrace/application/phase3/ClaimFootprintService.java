package com.threadtrace.application.phase3;

import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.lot.LotQueryService;
import com.threadtrace.application.phase3.PhaseThreeModels.ClaimLedgerRow;
import com.threadtrace.application.phase3.PhaseThreeModels.ClaimSummary;
import com.threadtrace.application.phase3.PhaseThreeModels.FootprintSummary;
import com.threadtrace.application.phase3.PhaseThreeModels.ImpactRow;
import com.threadtrace.application.security.BrandScope;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClaimFootprintService {
    private final PhaseThreeRepository repository;
    private final LotQueryService lots;

    public ClaimFootprintService(PhaseThreeRepository repository, LotQueryService lots) {
        this.repository = repository;
        this.lots = lots;
    }

    @Transactional(readOnly = true)
    public List<ClaimSummary> claims(BrandScope scope, UUID lotId) {
        LotView lot = lots.get(scope, lotId);
        Map<String, List<ClaimLedgerRow>> grouped =
                repository.claims(List.of(lotId)).stream().collect(java.util.stream.Collectors.groupingBy(
                        ClaimLedgerRow::claimType, LinkedHashMap::new, java.util.stream.Collectors.toList()));
        return grouped.entrySet().stream()
                .map(entry -> summarizeClaim(entry.getKey(), entry.getValue(), lot.massKg()))
                .toList();
    }

    @Transactional(readOnly = true)
    public FootprintSummary footprint(BrandScope scope, UUID lotId) {
        LotView lot = lots.get(scope, lotId);
        Map<String, BigDecimal> totals = new LinkedHashMap<>();
        repository.impacts(List.of(lotId)).forEach(row -> totals.merge(
                row.impactType(), row.amount(), BigDecimal::add));
        Map<String, BigDecimal> perPiece = new LinkedHashMap<>();
        if (lot.pieceCount() != null && lot.pieceCount() > 0) {
            BigDecimal pieces = BigDecimal.valueOf(lot.pieceCount());
            totals.forEach((type, total) ->
                    perPiece.put(type, total.divide(pieces, 9, RoundingMode.HALF_UP)));
        }
        return new FootprintSummary(lotId, lot.pieceCount(), Map.copyOf(totals), Map.copyOf(perPiece));
    }

    private ClaimSummary summarizeClaim(String type, List<ClaimLedgerRow> rows, BigDecimal massKg) {
        LocalDate today = LocalDate.now();
        BigDecimal certified = rows.stream()
                .filter(row -> row.eligible() && !row.validUntil().isBefore(today))
                .map(ClaimLedgerRow::quantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal percentage = massKg == null || massKg.signum() == 0
                ? BigDecimal.ZERO
                : certified.multiply(BigDecimal.valueOf(100)).divide(massKg, 6, RoundingMode.HALF_UP);
        boolean valid = certified.signum() > 0 && rows.stream()
                .anyMatch(row -> row.eligible() && !row.validUntil().isBefore(today));
        return new ClaimSummary(type, certified, percentage, valid);
    }
}
