package com.buddy.eldercompanion.document;

import com.buddy.eldercompanion.common.SecurityUtils;
import com.buddy.eldercompanion.document.dto.BuddyDocumentResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/** A buddy manages their own verification files: photo, ID proof and supporting documents. */
@RestController
@RequestMapping("/api/v1/buddies/me/documents")
@PreAuthorize("hasRole('BUDDY')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Buddy documents", description = "Photo, ID proof and supporting documents for verification")
public class BuddyDocumentController {

    private final BuddyDocumentService service;

    public BuddyDocumentController(BuddyDocumentService service) {
        this.service = service;
    }

    @Operation(summary = "Upload a photo, ID proof or supporting document (JPEG, PNG or PDF, up to 5 MB)",
            description = "A new PHOTO or ID_PROOF replaces the previous one. Up to 5 SUPPORTING documents.")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public BuddyDocumentResponse upload(@RequestParam DocumentType type,
                                        @RequestParam(required = false) String label,
                                        @RequestPart("file") MultipartFile file) {
        return service.upload(SecurityUtils.currentUserId(), type, label, file);
    }

    @Operation(summary = "List my documents (metadata only)")
    @GetMapping
    public List<BuddyDocumentResponse> list() {
        return service.list(SecurityUtils.currentUserId());
    }

    @Operation(summary = "Delete one of my supporting documents")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(SecurityUtils.currentUserId(), id);
    }
}
