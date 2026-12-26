package com.buddy.eldercompanion.document;

import com.buddy.eldercompanion.common.SecurityUtils;
import com.buddy.eldercompanion.storage.StoredFile;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.UUID;

/**
 * Streams uploaded files. Browsers cannot add an Authorization header to an image tag, so the
 * frontend fetches these with the token and shows the result; the files are never public.
 */
@RestController
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Buddy documents", description = "Reading photos and documents")
public class DocumentContentController {

    private final DocumentAccessService access;

    public DocumentContentController(DocumentAccessService access) {
        this.access = access;
    }

    @Operation(summary = "A buddy's profile photo (any signed-in user)")
    @GetMapping("/api/v1/buddies/{userId}/photo")
    public ResponseEntity<InputStreamResource> photo(@PathVariable UUID userId) {
        return stream(access.photoOf(userId), CacheControl.maxAge(Duration.ofMinutes(5)).cachePrivate());
    }

    @Operation(summary = "A document's file (its owner or an admin)")
    @GetMapping("/api/v1/documents/{id}/content")
    public ResponseEntity<InputStreamResource> content(@PathVariable UUID id) {
        StoredFile file = access.open(SecurityUtils.currentUserId(), SecurityUtils.hasRole("ADMIN"), id);
        return stream(file, CacheControl.noStore().cachePrivate());
    }

    private ResponseEntity<InputStreamResource> stream(StoredFile file, CacheControl cacheControl) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.size())
                .cacheControl(cacheControl)
                // A fixed name: the original file name is never stored or revealed.
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"document\"")
                .body(new InputStreamResource(file.content()));
    }
}
