package com.company.gymme.plan.ai

import com.company.gymme.gym.add.IdentifyErrors
import com.company.gymme.gym.add.NetworkStatus
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.util.concurrent.TimeUnit
import javax.inject.Inject

interface AiPlanGenerator {
    /** Asks the `generatePlan` function. Never throws except on cancellation. */
    suspend fun generate(language: String, inputs: AiPlanInputs): AiPlanResult
}

class FirebaseAiPlanGenerator @Inject constructor(
    private val functions: FirebaseFunctions,
    private val network: NetworkStatus,
) : AiPlanGenerator {
    override suspend fun generate(language: String, inputs: AiPlanInputs): AiPlanResult {
        if (!network.hasValidatedNetwork()) return AiPlanResult.Failed(AiPlanFailure.OFFLINE)
        return try {
            withTimeout(TIMEOUT_MS) {
                val callable = functions.getHttpsCallable("generatePlan").withTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
                val data = callable.call(mapOf("language" to language, "inputs" to inputs.toMap())).await().getData()
                AiPlanResultParser.parse(data)
            }
        } catch (e: TimeoutCancellationException) {
            failed(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(e)
        }
    }

    private fun failed(e: Throwable) =
        AiPlanResult.Failed(AiPlanFailure.valueOf(IdentifyErrors.failure(e, network.hasValidatedNetwork()).name))

    private companion object {
        const val TIMEOUT_MS = 130_000L
    }
}
