package com.threadtrace.application.phase3;

import com.threadtrace.application.error.BusinessRuleViolationException;
import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.lot.LotQueryService;
import com.threadtrace.application.lot.LotModels.LotView;
import com.threadtrace.application.party.PartyRepository;
import com.threadtrace.application.phase3.PhaseThreeModels.CertificateView;
import com.threadtrace.application.phase3.PhaseThreeModels.ClaimLedgerRow;
import com.threadtrace.application.phase3.PhaseThreeModels.CreateCertificateCommand;
import com.threadtrace.application.security.BrandScope;
import com.threadtrace.application.shared.PageResult;
import com.threadtrace.application.storage.DocumentStoragePort;
import com.threadtrace.application.storage.DocumentStoragePort.DocumentMetadata;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CertificateApplicationService {
    private final PhaseThreeRepository repository;
    private final DocumentStoragePort storage;
    private final LotQueryService lots;
    private final PartyRepository parties;

    public CertificateApplicationService(
            PhaseThreeRepository repository,
            DocumentStoragePort storage,
            LotQueryService lots,
            PartyRepository parties) {
        this.repository = repository;
        this.storage = storage;
        this.lots = lots;
        this.parties = parties;
    }

    @Transactional
    public CertificateView create(
            BrandScope scope,
            CreateCertificateCommand command,
            InputStream document,
            String filename,
            String contentType,
            long size)
            throws IOException {
        if (!scope.permits(command.brandId())) {
            throw new ResourceNotFoundException("Brand-scoped resource was not found");
        }
        if ((command.partyId() == null) == (command.lotId() == null)) {
            throw new BusinessRuleViolationException("Exactly one party or lot certificate scope is required");
        }
        if (command.validTo().isBefore(command.validFrom())) {
            throw new BusinessRuleViolationException("Certificate validity end cannot precede its start");
        }
        if (command.lotId() != null) {
            LotView lot = lots.get(scope, command.lotId());
            if (!lot.brandId().equals(command.brandId())) {
                throw new ResourceNotFoundException("Lot was not found");
            }
        } else if (!parties.canAccessParty(command.brandId(), false, command.partyId())) {
            throw new ResourceNotFoundException("Party was not found");
        }
        var claims = command.claims() == null ? java.util.List.<com.threadtrace.application.phase3.PhaseThreeModels.ClaimSeed>of() : command.claims();
        for (var claim : claims) {
            if (command.lotId() == null) {
                throw new BusinessRuleViolationException("Initial claims require a lot-scoped certificate");
            }
            if (!repository.certificateSupportsClaim(command.type(), claim.claimType())) {
                throw new BusinessRuleViolationException(
                        "Certificate type does not support claim " + claim.claimType());
            }
        }
        var stored = storage.store(document, new DocumentMetadata(filename, contentType, size));
        UUID id = repository.insertCertificate(
                command.brandId(),
                command.type(),
                command.issuer(),
                command.number(),
                command.validFrom(),
                command.validTo(),
                stored.storageKey(),
                stored.sha256(),
                command.metadata(),
                command.partyId(),
                command.lotId());
        claims.forEach(claim -> repository.insertClaim(new ClaimLedgerRow(
                command.lotId(),
                claim.claimType(),
                command.lotId(),
                id,
                claim.quantity(),
                claim.unitCode(),
                command.validTo(),
                1,
                true)));
        return repository.certificate(scope, id);
    }

    @Transactional(readOnly = true)
    public PageResult<CertificateView> list(BrandScope scope, int page, int size) {
        return repository.certificates(scope, page, size);
    }

    @Transactional(readOnly = true)
    public CertificateView get(BrandScope scope, UUID id) {
        return repository.certificate(scope, id);
    }

    @Transactional(readOnly = true)
    public InputStream open(BrandScope scope, UUID id) throws IOException {
        return storage.open(repository.certificate(scope, id).documentKey());
    }
}
