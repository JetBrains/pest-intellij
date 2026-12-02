package com.pestphp.pest.configuration

import com.jetbrains.php.testFramework.run.PhpTestDebugRunner
import org.jetbrains.annotations.ApiStatus

/**
 * Add support for Php's debug runners.
 */
@ApiStatus.Internal
class PestDebugRunner private constructor() :
    PhpTestDebugRunner<PestRunConfiguration>(PestRunConfiguration::class.java) {
    override fun getRunnerId(): String {
        return "PestDebugRunner"
    }
}
