package staticDetection.cache;

import staticDetection.model.VersionType;

import java.util.Optional;

public interface ClassificationCache {

    //cache key is the triple of registry, name and version
    Optional<VersionType> get(String registry, String name, String version);

    void put(String registry, String name, String version, VersionType type);

    //Persists any pending in-memory changes to durable storage
    void flush();

    //No-op cache used when mode=off is selected.
    ClassificationCache NOOP = new ClassificationCache() {
        @Override
        public Optional<VersionType> get(String registry, String name, String version) {
            return Optional.empty();
        }

        @Override
        public void put(String registry, String name, String version, VersionType type) {
            // intentionally empty
        }

        @Override
        public void flush() {
            // intentionally empty
        }
    };
}
