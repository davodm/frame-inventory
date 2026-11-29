package com.global.ct.frameinventory;

import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

@Import(MariaDbTestConfiguration.class)
@TestPropertySource(properties = "app.search.worker-enabled=false")
public abstract class MariaDbIntegrationTest {
}
