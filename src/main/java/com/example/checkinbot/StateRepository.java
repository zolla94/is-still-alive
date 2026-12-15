package com.example.checkinbot;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

@Repository
public class StateRepository {

    private static final Logger log = LoggerFactory.getLogger(StateRepository.class);

    private final ObjectMapper objectMapper;
    private final Path statePath;

    public StateRepository(ObjectMapper objectMapper, BotProperties props) {
        this.objectMapper = objectMapper;
        this.statePath = Path.of(props.stateFile());
    }

    public synchronized CheckState load() {
        if (Files.exists(statePath)) {
            try {
                return objectMapper.readValue(statePath.toFile(), CheckState.class);
            } catch (IOException e) {
                log.warn("state.json corrotto o illeggibile, rigenerazione in corso.", e);
            }
        }
        CheckState initial = new CheckState(Instant.now().getEpochSecond(), false);
        save(initial);
        return initial;
    }

    public synchronized void save(CheckState state) {
        try {
            if (statePath.getParent() != null) {
                Files.createDirectories(statePath.getParent());
            }
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(statePath.toFile(), state);
        } catch (IOException e) {
            log.error("Impossibile salvare lo stato su {}", statePath, e);
        }
    }
}
