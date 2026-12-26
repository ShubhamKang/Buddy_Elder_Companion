package com.buddy.eldercompanion.document;

/** What a buddy document is for. PHOTO and ID_PROOF are single slots; SUPPORTING can have several. */
public enum DocumentType {
    PHOTO,
    ID_PROOF,
    SUPPORTING;

    /** True for the types a buddy holds one of at a time. */
    public boolean isSingleSlot() {
        return this != SUPPORTING;
    }
}
