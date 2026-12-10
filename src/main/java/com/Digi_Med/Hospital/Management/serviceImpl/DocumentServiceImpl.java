package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.PatientDocument;
import com.Digi_Med.Hospital.Management.repository.PatientDocumentRepository;
import com.Digi_Med.Hospital.Management.repository.PatientRepository;
import com.Digi_Med.Hospital.Management.repository.UserRepository;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.DocumentService;
import com.Digi_Med.Hospital.Management.util.Hashing;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DocumentServiceImpl implements DocumentService {

    private final PatientDocumentRepository documents;
    private final PatientRepository patients;
    private final UserRepository users;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final AppProperties props;

    @Override
    @Transactional
    public RecordDtos.DocumentView upload(Long patientId, MultipartFile file, RecordDtos.DocumentUploadMeta meta) {
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleException("VALIDATION_FAILED", "Choose a file to upload", "file");
        }
        try {
            return RecordMapper.document(store(patientId, file.getOriginalFilename(), file.getContentType(), file.getBytes(), meta));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    @Transactional
    public PatientDocument store(Long patientId, String fileName, String declaredType, byte[] bytes, RecordDtos.DocumentUploadMeta meta) {
        Patient patient = patients.findById(patientId).orElseThrow(() -> new NotFoundException("Patient", patientId));
        if (bytes.length > props.storage().maxBytes()) {
            throw new BusinessRuleException("FILE_TOO_LARGE", "The file is larger than 20 MB.", "file");
        }
        String contentType = sniff(bytes);
        if (contentType == null) {
            throw new BusinessRuleException("FILE_TYPE", "Upload a PDF or a photo (JPEG or PNG).", "file");
        }
        String safeName = fileName == null || fileName.isBlank() ? "document" : Path.of(fileName).getFileName().toString();
        String key = patientId + "/" + UUID.randomUUID() + extension(contentType);
        Path target = root().resolve(key).normalize();
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot store document", e);
        }
        // if the database transaction rolls back, do not leave an orphan file behind
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        try {
                            Files.deleteIfExists(target);
                        } catch (IOException ignored) {
                            // best effort
                        }
                    }
                }
            });
        }

        PatientDocument d = new PatientDocument();
        d.setPatient(patient);
        d.setType(meta.type() == null ? PatientDocument.Type.REPORT : meta.type());
        d.setTitle(meta.title() == null || meta.title().isBlank() ? safeName : meta.title().trim());
        d.setFileName(safeName);
        d.setContentType(contentType);
        d.setSizeBytes(bytes.length);
        d.setStorageKey(key);
        d.setSha256(Hashing.sha256(bytes));
        d.setSource(meta.source());
        d.setDocumentDate(meta.documentDate());
        d.setUploadedAtRegistration(meta.uploadedAtRegistration());
        d.setUploadedBy(users.getReferenceById(currentUser.id()));
        documents.save(d);
        audit.record("UPLOAD", "PatientDocument", d.getId(), patientId, d.getType() + " " + d.getFileName() + " sha256=" + d.getSha256());
        return d;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecordDtos.DocumentView> list(Long patientId) {
        audit.recordView("PatientDocuments", patientId, patientId, null);
        return documents.findByPatientIdOrderByCreatedAtDesc(patientId).stream().map(RecordMapper::document).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Content content(Long documentId) {
        PatientDocument d = documents.findById(documentId).orElseThrow(() -> new NotFoundException("Document", documentId));
        audit.recordView("PatientDocument", documentId, d.getPatient().getId(), d.getFileName());
        try {
            return new Content(d.getFileName(), d.getContentType(), Files.readAllBytes(root().resolve(d.getStorageKey()).normalize()));
        } catch (IOException e) {
            throw new NotFoundException("Document file", documentId);
        }
    }

    private Path root() {
        return Path.of(props.storage().dir()).toAbsolutePath();
    }

    /** Decide the type from the bytes, never from the client's claim. */
    static String sniff(byte[] b) {
        if (b.length >= 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') {
            return "application/pdf";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        return null;
    }

    private static String extension(String contentType) {
        return switch (contentType) {
            case "application/pdf" -> ".pdf";
            case "image/jpeg" -> ".jpg";
            default -> ".png";
        };
    }
}
