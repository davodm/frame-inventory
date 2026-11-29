package com.global.ct.frameinventory;

import org.springframework.context.annotation.Import;

@Import(MariaDbTestConfiguration.class)
public abstract class MariaDbIntegrationTest {
}
