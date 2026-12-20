package com.glowandwick;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** Run explicitly against disposable PostgreSQL and Redis on a provisioned test network. */
@EnabledIfEnvironmentVariable(named = "GLOW_DISPOSABLE_TEST_STORE", matches = "true")
class ProvisionedStoreIT extends StoreWorkflowContract {}
