package com.threadtrace.web.publicsite;

import com.threadtrace.web.publicsite.dto.PublicPassportDto;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component("dpp")
public class PassportFormattingSupport {

    public String stageLabel(String processStep) {
        return PublicPassportDto.stageLabel(processStep);
    }

    public String shortRef(UUID shipmentId) {
        return PublicPassportDto.shortShipmentRef(shipmentId);
    }

    public BigDecimal totalFibre(Map<String, BigDecimal> composition) {
        return PublicPassportDto.totalFibre(composition);
    }
}
