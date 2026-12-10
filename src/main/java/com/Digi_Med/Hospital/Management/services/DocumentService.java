package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.models.PatientDocument;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Patient documents (referral letters, outside reports, NGS PDFs), stored on the hospital's own server. */
public interface DocumentService {

    RecordDtos.DocumentView upload(Long patientId, MultipartFile file, RecordDtos.DocumentUploadMeta meta);

    /** Stores bytes already read (e.g. an NGS PDF that is also parsed). */
    PatientDocument store(Long patientId, String fileName, String contentType, byte[] bytes, RecordDtos.DocumentUploadMeta meta);

    List<RecordDtos.DocumentView> list(Long patientId);

    Content content(Long documentId);

    record Content(String fileName, String contentType, byte[] bytes) { }
}
