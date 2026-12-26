package com.buddy.eldercompanion.storage;

class InMemoryFileStorageTest extends FileStorageContractTest {

    private final InMemoryFileStorage storage = new InMemoryFileStorage();

    @Override
    FileStorage storage() {
        return storage;
    }
}
