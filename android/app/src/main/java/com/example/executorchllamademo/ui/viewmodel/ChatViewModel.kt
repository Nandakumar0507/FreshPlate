/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the BSD-style license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.example.executorchllamademo.ui.viewmodel

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.example.executorchllamademo.BackendType
import com.example.executorchllamademo.AppSettings
import com.example.executorchllamademo.DemoSharedPreferences
import com.example.executorchllamademo.ETImage
import com.example.executorchllamademo.food.FoodClassifier
import com.example.executorchllamademo.food.MobileClipClassifier
import com.example.executorchllamademo.food.UsdaFoodSearch
import com.example.executorchllamademo.food.OfflineNutritionCalculator
import com.example.executorchllamademo.ETLogging
import com.example.executorchllamademo.Message
import com.example.executorchllamademo.MessageType
import com.example.executorchllamademo.ModelConfiguration
import com.example.executorchllamademo.ModelType
import com.example.executorchllamademo.ModelUtils
import com.example.executorchllamademo.PromptFormat
import com.example.executorchllamademo.ModuleSettings
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.InstanceCreator
import com.google.gson.reflect.TypeToken
import org.json.JSONException
import org.json.JSONObject
import org.pytorch.executorch.ExecutorchRuntimeException
import org.pytorch.executorch.extension.llm.LlmCallback
import org.pytorch.executorch.extension.llm.LlmModule
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.Executor
import java.util.concurrent.Executors

class ChatViewModel(application: Application) : AndroidViewModel(application), LlmCallback {

    private val _messages = mutableStateListOf<Message>()
    val messages: List<Message> = _messages

    var inputText by mutableStateOf("")
    var isModelReady by mutableStateOf(false)
    var isGenerating by mutableStateOf(false)
    var thinkMode by mutableStateOf(false)
    var showMediaSelector by mutableStateOf(false)
    var ramUsage by mutableStateOf("0 MB")
    var showMediaButtons by mutableStateOf(false)
    var supportsImageInput by mutableStateOf(false)
    var supportsAudioInput by mutableStateOf(false)

    // Thinking mode state: tracks whether we're inside a <think>...</think> block
    private var isInThinkingBlock = false

    private val _selectedImages = mutableStateListOf<Uri>()
    val selectedImages: List<Uri> = _selectedImages

    // Dialog states
    var showModelLoadErrorDialog by mutableStateOf(false)
    var modelLoadError by mutableStateOf("")

    // LoRA mode state
    var isLoraMode by mutableStateOf(false)
        private set
    var availableModels by mutableStateOf<List<ModelConfiguration>>(emptyList())
        private set
    var activeModelId by mutableStateOf("")
        private set

    // Map of loaded LlmModules by model ID for LoRA mode
    private val loadedModules = mutableMapOf<String, LlmModule>()

    private var module: LlmModule? = null
    private var resultMessage: Message? = null
    private val demoSharedPreferences = DemoSharedPreferences(application)
    private var currentSettingsFields = ModuleSettings()
    private var appSettings = AppSettings()
    private var promptID = 0
    private var sawStartHeaderId = false
    private var audioFileToPrefill: String? = null
    private var shouldAddSystemPrompt = true

    private val executor: Executor = Executors.newSingleThreadExecutor()
    private val contentResolver = application.contentResolver
    private val foodClassifier = FoodClassifier(application)
    private val mobileClipClassifier = MobileClipClassifier(application)
    private val usdaFoodSearch = UsdaFoodSearch(application)
    private val offlineNutritionCalculator = OfflineNutritionCalculator(application)

    // Latest successfully calculated food assessment for Llama follow-up questions.
    private var latestNutritionEstimate:
        com.example.executorchllamademo.food.NutritionEstimate? = null

    // Food confirmation is handled offline, independently of Llama.
    var pendingFoodName by mutableStateOf<String?>(null)
        private set


    init {
        // Check for clear chat history flag BEFORE loading saved messages
        val moduleSettings = demoSharedPreferences.getModuleSettings()
        appSettings = demoSharedPreferences.getAppSettings()
        if (moduleSettings.isClearChatHistory) {
            // Clear the flag and don't load messages
            // Keep isLoadModel flag so model still loads in checkAndLoadSettings()
            demoSharedPreferences.removeExistingMessages()
            demoSharedPreferences.saveModuleSettings(moduleSettings.copy(isClearChatHistory = false))
            // Don't update currentSettingsFields here - let checkAndLoadSettings() handle it
            // so it detects the change and loads the model if needed
        } else {
            loadSavedMessages()
        }
    }

    private fun loadSavedMessages() {
        val appSettings = demoSharedPreferences.getAppSettings()
        // Only load saved messages if saveChatHistory is enabled
        if (!appSettings.saveChatHistory) {
            // Clear any existing saved messages since saving is disabled
            demoSharedPreferences.removeExistingMessages()
            return
        }

        val existingMsgJSON = demoSharedPreferences.getSavedMessages()
        if (existingMsgJSON.isNotEmpty()) {
            // Use InstanceCreator so that Gson calls the Message constructor (which
            // assigns default values like id = UUID). Without this, Gson uses
            // Unsafe.allocateInstance() and fields missing from old JSON become null.
            val gson = GsonBuilder()
                .registerTypeAdapter(Message::class.java, InstanceCreator<Message> {
                    Message("", false, MessageType.TEXT, 0)
                })
                .create()
            val type = object : TypeToken<ArrayList<Message>>() {}.type
            val savedMessages: ArrayList<Message>? = gson.fromJson(existingMsgJSON, type)
            savedMessages?.let {
                _messages.addAll(it)
                promptID = _messages.maxOfOrNull { msg -> msg.promptID }?.plus(1) ?: 0
            }
        }
    }

    fun saveMessages() {
        val appSettings = demoSharedPreferences.getAppSettings()
        // Only save messages if saveChatHistory is enabled
        if (appSettings.saveChatHistory) {
            demoSharedPreferences.addMessages(_messages.toList())
        } else {
            // Make sure no messages are persisted
            demoSharedPreferences.removeExistingMessages()
        }
    }

    private val systemPromptMessage = "To get started, select your desired model and tokenizer from the top right corner"

    fun checkAndLoadSettings() {
        val updatedSettingsFields = demoSharedPreferences.getModuleSettings()
        appSettings = demoSharedPreferences.getAppSettings()
        val isUpdated = currentSettingsFields != updatedSettingsFields
        val isLoadModel = updatedSettingsFields.isLoadModel

        // Update LoRA mode state
        isLoraMode = updatedSettingsFields.isLoraMode
        availableModels = updatedSettingsFields.models
        activeModelId = updatedSettingsFields.activeModelId

        if (isUpdated) {
            val settingsAfterClear = checkForClearChatHistory(updatedSettingsFields)

            if (isLoadModel) {
                // Update local copy BEFORE checking media capabilities
                val settingsWithLoadFlagCleared = settingsAfterClear.copy(isLoadModel = false)
                currentSettingsFields = settingsWithLoadFlagCleared
                demoSharedPreferences.saveModuleSettings(settingsWithLoadFlagCleared)

                // Update media capabilities after settings are updated
                setBackendMode(settingsAfterClear.backendType)

                if (isLoraMode && settingsAfterClear.hasModels()) {
                    // LoRA mode: Load all configured models
                    loadLoraModels(settingsAfterClear)
                } else {
                    // Legacy single-model mode
                    loadLocalModelAndParameters(
                        settingsAfterClear.modelFilePath,
                        settingsAfterClear.tokenizerFilePath,
                        settingsAfterClear.dataPath,
                        settingsAfterClear.temperature.toFloat()
                    )
                }
            } else {
                currentSettingsFields = settingsAfterClear.copy()
                // Update media capabilities after settings are updated
                setBackendMode(settingsAfterClear.backendType)
                if (module == null && loadedModules.isEmpty()) {
                    addSystemMessage(systemPromptMessage)
                }
            }
        } else {
            // Settings unchanged, but still update media capabilities for current settings
            setBackendMode(updatedSettingsFields.backendType)
            val modelPath = updatedSettingsFields.modelFilePath
            val tokenizerPath = updatedSettingsFields.tokenizerFilePath
            if (modelPath.isEmpty() || tokenizerPath.isEmpty()) {
                if (!isLoraMode || !updatedSettingsFields.hasModels()) {
                    addSystemMessage(systemPromptMessage)
                }
            }
        }
    }

    /**
     * Loads all models configured in LoRA mode.
     */
    private fun loadLoraModels(settings: ModuleSettings) {
        Thread {
            val sharedDataPath = settings.getEffectiveDataPath()

            // Build detailed loading message with args for each model
            val loadingDetails = StringBuilder("Loading ${settings.models.size} LoRA model(s):\n")
            settings.models.forEachIndexed { index, modelConfig ->
                if (modelConfig.isValid()) {
                    val dataFiles = mutableListOf<String>()
                    if (sharedDataPath.isNotEmpty()) {
                        dataFiles.add(sharedDataPath)
                    }
                    dataFiles.addAll(modelConfig.adapterFilePaths)

                    loadingDetails.append("\n${index + 1}. ${modelConfig.displayName}\n")
                    loadingDetails.append("   PTE: ${modelConfig.modelFilePath.substringAfterLast('/')}\n")
                    loadingDetails.append("   Tokenizer: ${modelConfig.tokenizerFilePath.substringAfterLast('/')}\n")
                    loadingDetails.append("   Data files: ${if (dataFiles.isEmpty()) "none" else dataFiles.joinToString(", ") { it.substringAfterLast('/') }}\n")
                }
            }

            val modelLoadingMessage = Message(loadingDetails.toString(), false, MessageType.SYSTEM, 0)
            _messages.add(modelLoadingMessage)
            isModelReady = false

            var loadedCount = 0
            var firstLoadedModelId: String? = null

            for (modelConfig in settings.models) {
                if (!modelConfig.isValid()) continue

                try {
                    // Build dataFiles list: foundation PTD + adapter PTDs
                    val dataFiles = mutableListOf<String>()
                    if (sharedDataPath.isNotEmpty()) {
                        dataFiles.add(sharedDataPath)
                    }
                    dataFiles.addAll(modelConfig.adapterFilePaths)

                    val dataFilesLog = if (dataFiles.isEmpty()) "no data files" else dataFiles.joinToString(", ")
                    ETLogging.getInstance().log(
                        "LoRA: Loading model ${modelConfig.displayName} with tokenizer ${modelConfig.tokenizerFilePath}, data files: $dataFilesLog"
                    )

                    val runStartTime = System.currentTimeMillis()
                    val llmModule = LlmModule(
                        ModelUtils.getModelCategory(modelConfig.modelType, modelConfig.backendType),
                        modelConfig.modelFilePath,
                        modelConfig.tokenizerFilePath,
                        modelConfig.temperature.toFloat(),
                        sharedDataPath
                    )

                    llmModule.load()
                    val loadDuration = System.currentTimeMillis() - runStartTime

                    // Store in map
                    loadedModules[modelConfig.id] = llmModule
                    loadedCount++

                    if (firstLoadedModelId == null) {
                        firstLoadedModelId = modelConfig.id
                    }

                    ETLogging.getInstance().log(
                        "LoRA: Loaded ${modelConfig.displayName} in ${loadDuration.toFloat() / 1000} sec"
                    )
                } catch (e: ExecutorchRuntimeException) {
                    ETLogging.getInstance().log("LoRA: Failed to load ${modelConfig.displayName}: ${e.message}")
                    _messages.add(Message("Failed to load ${modelConfig.displayName}: ${e.message}", false, MessageType.SYSTEM, 0))
                }
            }

            _messages.remove(modelLoadingMessage)

            if (loadedCount > 0) {
                // Set the active module
                val activeId = if (settings.activeModelId.isNotEmpty() && loadedModules.containsKey(settings.activeModelId)) {
                    settings.activeModelId
                } else {
                    firstLoadedModelId ?: ""
                }

                activeModelId = activeId
                module = loadedModules[activeId]

                val activeModelName = settings.getModelById(activeId)?.displayName ?: "Unknown"
                _messages.add(Message(
                    "Successfully loaded $loadedCount model(s). Active: $activeModelName. Use the switch button to change models.",
                    false, MessageType.SYSTEM, 0
                ))
                isModelReady = true
            } else {
                _messages.add(Message("No models loaded. Please check your configuration.", false, MessageType.SYSTEM, 0))
                isModelReady = false
            }
        }.start()
    }

    /**
     * Switches to a different model in LoRA mode.
     * Creates a new LlmModule with the selected PTE and the same PTD.
     */
    fun switchToModel(modelId: String) {
        if (!isLoraMode) return
        if (isGenerating) {
            addSystemMessage("Cannot switch models while generating. Please wait or stop generation.")
            return
        }

        val modelConfig = currentSettingsFields.getModelById(modelId)
        if (modelConfig == null) {
            addSystemMessage("Model not found.")
            return
        }

        // Check if model is already loaded
        if (loadedModules.containsKey(modelId)) {
            // Just switch to the already loaded module
            module = loadedModules[modelId]
            activeModelId = modelId

            // Update settings with new active model
            currentSettingsFields = currentSettingsFields.setActiveModel(modelId)
            demoSharedPreferences.saveModuleSettings(currentSettingsFields)

            addSystemMessage("Switched to ${modelConfig.displayName}")
            ETLogging.getInstance().log("LoRA: Switched to already loaded model ${modelConfig.displayName}")
        } else {
            // Need to load the model first
            Thread {
                val sharedDataPath = currentSettingsFields.getEffectiveDataPath()
                addSystemMessage("Loading ${modelConfig.displayName}...")
                isModelReady = false

                try {
                    // Build dataFiles list: foundation PTD + adapter PTDs
                    val dataFiles = mutableListOf<String>()
                    if (sharedDataPath.isNotEmpty()) {
                        dataFiles.add(sharedDataPath)
                    }
                    dataFiles.addAll(modelConfig.adapterFilePaths)

                    val runStartTime = System.currentTimeMillis()
                    val llmModule = LlmModule(
                        ModelUtils.getModelCategory(modelConfig.modelType, modelConfig.backendType),
                        modelConfig.modelFilePath,
                        modelConfig.tokenizerFilePath,
                        modelConfig.temperature.toFloat(),
                        sharedDataPath
                    )

                    llmModule.load()
                    val loadDuration = System.currentTimeMillis() - runStartTime

                    // Store and switch
                    loadedModules[modelId] = llmModule
                    module = llmModule
                    activeModelId = modelId

                    // Update settings
                    currentSettingsFields = currentSettingsFields.setActiveModel(modelId)
                    demoSharedPreferences.saveModuleSettings(currentSettingsFields)

                    addSystemMessage("Switched to ${modelConfig.displayName} (loaded in ${loadDuration.toFloat() / 1000} sec)")
                    ETLogging.getInstance().log("LoRA: Loaded and switched to ${modelConfig.displayName} in ${loadDuration.toFloat() / 1000} sec")
                    isModelReady = true
                } catch (e: ExecutorchRuntimeException) {
                    addSystemMessage("Failed to load ${modelConfig.displayName}: ${e.message}")
                    ETLogging.getInstance().log("LoRA: Failed to load ${modelConfig.displayName}: ${e.message}")
                    isModelReady = loadedModules.isNotEmpty()
                }
            }.start()
        }
    }

    private fun setBackendMode(backendType: BackendType) {
        // Media buttons visibility depends on backend (MediaTek doesn't support media)
        val backendSupportsMedia = when (backendType) {
            BackendType.XNNPACK, BackendType.QUALCOMM, BackendType.VULKAN -> true
            BackendType.MEDIATEK -> false
        }
        updateMediaCapabilities(backendSupportsMedia)
    }

    private fun updateMediaCapabilities(backendSupportsMedia: Boolean) {
        // In LoRA mode, use foundation model type; otherwise use regular model type
        val modelType = if (currentSettingsFields.isLoraMode) {
            currentSettingsFields.foundationModelType
        } else {
            currentSettingsFields.modelType
        }

        supportsImageInput = backendSupportsMedia && modelType.supportsImage()
        supportsAudioInput = backendSupportsMedia && modelType.supportsAudio()
        showMediaButtons = true
        ETLogging.getInstance().log("updateMediaCapabilities: modelType=$modelType, supportsImage=${modelType.supportsImage()}, supportsAudio=${modelType.supportsAudio()}, showMediaButtons=$showMediaButtons")
    }

    private fun getCapabilityDescription(modelType: ModelType): String {
        return when {
            modelType.supportsImage() && modelType.supportsAudio() ->
                "You can send text, images, or audio for inference."
            modelType.supportsImage() ->
                "You can send text or images for inference."
            modelType.supportsAudio() ->
                "You can send text or audio for inference."
            else ->
                "You can send text for inference."
        }
    }

    private fun checkForClearChatHistory(updatedSettingsFields: ModuleSettings): ModuleSettings {
        if (updatedSettingsFields.isClearChatHistory) {
            _messages.clear()
            latestNutritionEstimate = null
            demoSharedPreferences.removeExistingMessages()
            val clearedSettings = updatedSettingsFields.copy(isClearChatHistory = false)
            demoSharedPreferences.saveModuleSettings(clearedSettings)
            module?.resetContext()
            shouldAddSystemPrompt = true
            promptID = 0
            return clearedSettings
        }
        return updatedSettingsFields
    }

    private fun loadLocalModelAndParameters(
        modelFilePath: String,
        tokenizerFilePath: String,
        dataPath: String,
        temperature: Float
    ) {
        Thread {
            setLocalModel(modelFilePath, tokenizerFilePath, dataPath, temperature)
        }.start()
    }

    private fun setLocalModel(
        modelPath: String,
        tokenizerPath: String,
        dataPath: String,
        temperature: Float
    ) {
        val modelLoadingMessage = Message("Loading model...", false, MessageType.SYSTEM, 0)
        ETLogging.getInstance().log(
            "Loading model $modelPath with tokenizer $tokenizerPath data path $dataPath"
        )

        isModelReady = false
        _messages.add(modelLoadingMessage)

        val runStartTime = System.currentTimeMillis()
        module = if (dataPath.isEmpty()) {
            LlmModule(
                ModelUtils.getModelCategory(
                    currentSettingsFields.modelType,
                    currentSettingsFields.backendType
                ),
                modelPath,
                tokenizerPath,
                temperature
            )
        } else {
            LlmModule(
                ModelUtils.getModelCategory(
                    currentSettingsFields.modelType,
                    currentSettingsFields.backendType
                ),
                modelPath,
                tokenizerPath,
                temperature,
                dataPath
            )
        }

        var loadDuration = System.currentTimeMillis() - runStartTime
        var modelInfo: String

        var loadSuccess = false
        try {
            module?.load()
            val pteName = modelPath.substringAfterLast('/')
            val tokenizerName = tokenizerPath.substringAfterLast('/')
            val capabilityText = getCapabilityDescription(currentSettingsFields.modelType)
            modelInfo = "Successfully loaded model. $pteName and tokenizer $tokenizerName in ${loadDuration.toFloat() / 1000} sec. $capabilityText"

            if (currentSettingsFields.modelType == ModelType.LLAVA_1_5) {
                val llavaPresetPrompt = PromptFormat.getLlavaPresetPrompt()
                ETLogging.getInstance().log("Llava start prefill prompt: $llavaPresetPrompt")
                module?.prefillPrompt(llavaPresetPrompt)
                ETLogging.getInstance().log("Llava completes prefill prompt")
            }
            loadSuccess = true
        } catch (e: ExecutorchRuntimeException) {
            modelInfo = "Model load failure: ${e.message}"
            loadDuration = 0
            modelLoadError = modelInfo
            showModelLoadErrorDialog = true
        }

        val modelLoadedMessage = Message(modelInfo, false, MessageType.SYSTEM, 0)
        val modelLoggingInfo = "Model path: $modelPath\n" +
                "Tokenizer path: $tokenizerPath\n" +
                "Backend: ${currentSettingsFields.backendType}\n" +
                "ModelType: ${ModelUtils.getModelCategory(currentSettingsFields.modelType, currentSettingsFields.backendType)}\n" +
                "Temperature: $temperature\n" +
                "Model loaded time: $loadDuration ms"
        ETLogging.getInstance().log("Load complete. $modelLoggingInfo")

        isModelReady = loadSuccess
        _messages.remove(modelLoadingMessage)
        _messages.add(modelLoadedMessage)
    }

    fun updateMemoryUsage() {
        val context = getApplication<Application>()
        val memoryInfo = ActivityManager.MemoryInfo()
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return
        activityManager.getMemoryInfo(memoryInfo)
        val processPss = android.os.Debug.getPss()
        ramUsage = "App PSS: ${processPss / 1024} MiB"
    }

    fun toggleThinkMode() {
        thinkMode = !thinkMode
        val thinkingModeText = if (thinkMode) "on" else "off"
        _messages.add(Message("Thinking mode is $thinkingModeText", false, MessageType.SYSTEM, 0))
    }

    fun toggleMediaSelector() {
        showMediaSelector = !showMediaSelector
    }

    fun addImage(uri: Uri) {
        if (_selectedImages.size < MAX_NUM_OF_IMAGES) {
            _selectedImages.add(uri)
            prefillImageIfNeeded()
        }
    }

    fun removeImage(uri: Uri) {
        _selectedImages.remove(uri)
    }

    fun clearImages() {
        _selectedImages.clear()
    }

    fun setAudioFile(path: String) {
        audioFileToPrefill = path
        _messages.add(Message("Selected audio: $path", false, MessageType.SYSTEM, 0))
    }

    private fun prefillImageIfNeeded() {
        if (currentSettingsFields.modelType == ModelType.LLAVA_1_5 ||
            currentSettingsFields.modelType == ModelType.GEMMA_3
        ) {
            val processedImageList = getProcessedImagesForModel(_selectedImages)
            if (processedImageList.isNotEmpty()) {
                _messages.add(
                    Message("Starting image prefill.", false, MessageType.SYSTEM, 0)
                )
                executor.execute {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_MORE_FAVORABLE)
                    ETLogging.getInstance().log("Starting runnable prefill image")
                    val img = processedImageList[0]
                    ETLogging.getInstance().log("Starting prefill image")
                    if (currentSettingsFields.modelType == ModelType.LLAVA_1_5) {
                        module?.prefillImages(
                            img.getInts(),
                            img.width,
                            img.height,
                            ModelUtils.VISION_MODEL_IMAGE_CHANNELS
                        )
                    } else if (currentSettingsFields.modelType == ModelType.GEMMA_3) {
                        val gemmaPreImagePrompt = PromptFormat.getGemmaPreImagePrompt()
                        ETLogging.getInstance().log("Gemma prefill pre-image prompt: $gemmaPreImagePrompt")
                        module?.prefillPrompt(gemmaPreImagePrompt)
                        module?.prefillImages(
                            img.getFloats(),
                            img.width,
                            img.height,
                            ModelUtils.VISION_MODEL_IMAGE_CHANNELS
                        )
                    }
                }
            }
        }
    }

    private fun getInputImageSideSize(): Int {
        return when (currentSettingsFields.modelType) {
            ModelType.LLAVA_1_5 -> 336
            ModelType.GEMMA_3 -> 896
            else -> throw IllegalArgumentException("Unsupported model type: ${currentSettingsFields.modelType}")
        }
    }

    private fun getProcessedImagesForModel(uris: List<Uri>): List<ETImage> {
        val imageList = mutableListOf<ETImage>()
        uris.forEach { uri ->
            imageList.add(ETImage(contentResolver, uri, getInputImageSideSize()))
        }
        return imageList
    }

    fun sendMessage() {
        if (inputText.trim().isEmpty() && _selectedImages.isEmpty()) return
        if (isGenerating) return

        // Handle pending food confirmation locally without loading Llama.
        if (_selectedImages.isEmpty() && pendingFoodName != null) {
            val reply = inputText.trim()
            val predictedFood = pendingFoodName ?: return

            val confirmedFood = when {
                reply.matches(Regex("(?i)^(yes|yes\\.|correct|correct\\.|yeah|yep)$")) ->
                    predictedFood
                reply.matches(Regex("(?i)^(no|no\\.|incorrect|wrong)$")) ->
                    null
                else -> {
                    val correction = reply.replace(
                        Regex("(?i)^\\s*(no[,!.]?\\s*)?(this is|it is|it's|the food is)\\s+"),
                        ""
                    ).trim().trimEnd('.', '!')
                    correction.takeIf { it.isNotBlank() }
                }
            }

            val messageId = promptID++
            _messages.add(Message(reply, true, MessageType.TEXT, messageId))
            inputText = ""

            if (confirmedFood == null) {
                _messages.add(
                    Message(
                        "Please tell me the correct food name, for example: chicken biryani.",
                        false,
                        MessageType.TEXT,
                        messageId
                    )
                )
            } else {
                pendingFoodName = null
                latestNutritionEstimate = null
                executor.execute {
                    val response = try {
                        val estimate = offlineNutritionCalculator.estimate(confirmedFood)
                        latestNutritionEstimate = estimate

                        if (estimate == null) {
                            "Recognized food: $confirmedFood\n" +
                                "Nutrition estimate unavailable for this food."
                        } else {
                            val locale = java.util.Locale.US
                            val calories = String.format(locale, "%.0f", estimate.caloriesKcal)
                            val protein = String.format(locale, "%.1f", estimate.proteinGrams)
                            val carbs = String.format(locale, "%.1f", estimate.carbohydratesGrams)
                            val fat = String.format(locale, "%.1f", estimate.fatGrams)

                            val catalog =
                                com.example.executorchllamademo.food.OfflineNutritionCatalog(
                                    getApplication()
                                )
                            val method = catalog.method(estimate.foodName)
                            val isRecipe = method == "assumed_recipe" ||
                                method == "existing_recipe"
                            val isBiryani = estimate.foodName.trim()
                                .equals("chicken biryani", ignoreCase = true)

                            buildString {
                                appendLine("**Food Identified: ${estimate.foodName}**")
                                appendLine()
                                appendLine(
                                    if (isRecipe) {
                                        "**Approximate Nutrition — Assumed Recipe**"
                                    } else {
                                        "**Approximate Nutrition — USDA Reference**"
                                    }
                                )
                                appendLine()
                                appendLine("**Serving Information:**")
                                appendLine()
                                if (estimate.servingGrams > 0) {
                                    appendLine(
                                        "Assumed serving: ${estimate.servingGrams} g. " +
                                            "This weight was not measured from the photograph."
                                    )
                                } else {
                                    appendLine(
                                        "Finished cooked serving weight is not established. " +
                                            "The nutrition totals use assumed ingredient quantities."
                                    )
                                }
                                appendLine()

                                if (isBiryani) {
                                    appendLine("**Assumed Ingredients and Portions:**")
                                    appendLine()
                                    appendLine("- Cooked white rice: 160 g")
                                    appendLine("- Cooked chicken: 75 g")
                                    appendLine("- Vegetable oil: 15 g")
                                    appendLine(
                                        "- Spices and other ingredients are not included."
                                    )
                                } else if (isRecipe) {
                                    appendLine("**Recipe Estimation Method:**")
                                    appendLine()
                                    appendLine(
                                        "Nutrition is calculated from assumed ingredient " +
                                            "quantities using the offline USDA database. " +
                                            "The actual recipe and cooked yield have not been verified."
                                    )
                                } else {
                                    appendLine("**USDA Reference Food:**")
                                    appendLine()
                                    appendLine(
                                        catalog.referenceDescription(estimate.foodName)
                                            ?: "Reference description unavailable"
                                    )
                                    appendLine()
                                    appendLine(
                                        "This is an approximate reference-food match, " +
                                            "not a measured ingredient breakdown."
                                    )
                                }

                                appendLine()
                                appendLine("**Estimated Nutritional Values:**")
                                appendLine()
                                appendLine("- **Calories:** $calories kcal")
                                appendLine("- **Protein:** $protein g")
                                appendLine("- **Carbohydrates:** $carbs g")
                                appendLine("- **Fat:** $fat g")
                                appendLine()
                                appendLine("**Brief Nutrition Assessment:**")
                                appendLine()
                                appendLine(
                                    "These values are illustrative estimates. " +
                                        "Actual nutrition depends on ingredients, " +
                                        "preparation, cooking yield, and portion size."
                                )
                                appendLine()
                                append(
                                    "**Note:** Calculated offline using USDA nutrition data. " +
                                        "The photograph identifies a possible food category; " +
                                        "it does not measure ingredients, quantities, or serving weight."
                                )
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("ChatViewModel", "Nutrition estimation failed", e)
                        "Recognized food: $confirmedFood\\n" +
                            "Nutrition estimate unavailable."
                    }

                    _messages.add(
                        Message(response, false, MessageType.TEXT, messageId)
                    )
                }
            }
            return
        }

        // Food photos use the separate offline ExecuTorch classifier.
        // Do not require Llama readiness or generate nutrition here.
        if (_selectedImages.isNotEmpty() &&
            ModelUtils.getModelCategory(
                currentSettingsFields.modelType,
                currentSettingsFields.backendType
            ) != ModelUtils.VISION_MODEL
        ) {
            val imageUri = _selectedImages.first()
            val useExperimental = inputText.trim().equals("mobilenet", ignoreCase = true)
            latestNutritionEstimate = null
            val imagePromptId = promptID++

            _messages.add(
                Message(imageUri.toString(), true, MessageType.IMAGE, imagePromptId)
            )

            _selectedImages.clear()
            inputText = ""
            showMediaSelector = false
            isGenerating = true

            executor.execute {
                val response = try {
                    val recognition = if (useExperimental) {
                        val source = android.graphics.ImageDecoder.createSource(getApplication<android.app.Application>().contentResolver, imageUri)
                        val bitmap = android.graphics.ImageDecoder.decodeBitmap(source) { decoder, _, _ -> decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE }
                        try {
                            com.example.executorchllamademo.food.FreshPlateExperimentalClassifier(getApplication<android.app.Application>()).use { classifier ->
                                val predictions = classifier.classify(bitmap)
                                Pair(predictions.first().label.replace('_', ' '), "MobileNetV3 suggestions: " + predictions.joinToString(", ") { it.label.replace('_', ' ') })
                            }
                        } finally { bitmap.recycle() }
                    } else try {
                        val prediction = mobileClipClassifier.classifyImageUri(imageUri)
                        val foodName = prediction.foodName.replace('_', ' ')
                        val similarity = String.format(
                            java.util.Locale.US, "%.4f", prediction.similarity
                        )
                        Pair(foodName, "MobileCLIP2 similarity: $similarity")
                    } catch (mobileClipError: Exception) {
                        Log.w(
                            "ChatViewModel",
                            "MobileCLIP2 failed; falling back to Food-101",
                            mobileClipError
                        )
                        val prediction = foodClassifier.classifyImageUri(imageUri)
                        val foodName = prediction.foodName.replace('_', ' ')
                        val confidence = prediction.confidence * 100f
                        Pair(
                            foodName,
                            "Food-101 confidence: " +
                                String.format(java.util.Locale.US, "%.1f", confidence) + "%"
                        )
                    }

                    val foodName = recognition.first
                    pendingFoodName = foodName

                    "Possible food: $foodName\n" +
                        "${recognition.second}\n" +
                        "Please confirm: is this the correct food? " +
                        "No nutrition calculation has been performed."
                } catch (e: Exception) {
                    Log.e("ChatViewModel", "Food classification failed", e)
                    "Food recognition failed: " +
                        (e.message ?: "Unknown error")
                }

                _messages.add(
                    Message(response, false, MessageType.TEXT, imagePromptId)
                )
                isGenerating = false
            }
            return
        }

        if (!isModelReady) return

        // Add selected images to chat
        for (imageURI in _selectedImages) {
            _messages.add(Message(imageURI.toString(), true, MessageType.IMAGE, 0))
        }

        val rawPrompt = inputText
        val foodImageUris = _selectedImages.toList()
        val includeSystemPrompt = shouldAddSystemPrompt

        // Ground text-only follow-up questions in the latest USDA estimate.
        // Do not modify the user's visible chat message.
        val nutritionSnapshot =
            if (foodImageUris.isEmpty()) latestNutritionEstimate else null

        val groundedPrompt = if (nutritionSnapshot != null) {
            val estimate = nutritionSnapshot
            val locale = java.util.Locale.US

            fun nutrient(value: Double): String =
                String.format(locale, "%.1f", value)

            val servingDescription =
                if (estimate.servingGrams > 0) {
                    "Assumed serving weight: ${estimate.servingGrams} g."
                } else {
                    "Finished cooked serving weight is unknown. " +
                        "Totals are based on assumed ingredient quantities."
                }

            """
            NUTRITION CONTEXT FROM THE APP'S OFFLINE USDA CALCULATOR:
            Confirmed food: ${estimate.foodName}
            $servingDescription
            Estimated calories: ${nutrient(estimate.caloriesKcal)} kcal
            Estimated protein: ${nutrient(estimate.proteinGrams)} g
            Estimated carbohydrates: ${nutrient(estimate.carbohydratesGrams)} g
            Estimated fat: ${nutrient(estimate.fatGrams)} g

            IMPORTANT INSTRUCTIONS:
            Use these estimates as the nutrition data for this meal.
            Do not replace them with generic values for another serving size.
            These are approximate values, not measured from the photograph.
            Do not invent sugar, fiber, sodium, or other nutrient measurements.
            Do not claim that a single meal meets daily nutrition requirements.
            Explain limitations and uncertainty where relevant.
            Answer the user's question directly in about 100 words.
            Give practical suggestions when requested.

            USER QUESTION:
            $rawPrompt
            """.trimIndent()
        } else {
            rawPrompt
        }

        var finalPrompt: String

        if (currentSettingsFields.modelType == ModelType.LLAVA_1_5 && _selectedImages.isNotEmpty()) {
            finalPrompt = PromptFormat.getLlavaMultimodalUserPrompt()
                .replace(PromptFormat.USER_PLACEHOLDER, rawPrompt)
        } else if (currentSettingsFields.modelType == ModelType.GEMMA_3 && _selectedImages.isNotEmpty()) {
            finalPrompt = PromptFormat.getGemmaMultimodalUserPrompt()
                .replace(PromptFormat.USER_PLACEHOLDER, rawPrompt)
        } else {
            finalPrompt = (if (shouldAddSystemPrompt) currentSettingsFields.getFormattedSystemPrompt() else "") +
                    currentSettingsFields.getFormattedUserPrompt(groundedPrompt, thinkMode)
        }
        shouldAddSystemPrompt = false

        // Add user message
        _messages.add(Message(rawPrompt, true, MessageType.TEXT, promptID))
        inputText = ""

        // Create result message placeholder
        resultMessage = Message("", false, MessageType.TEXT, promptID)
        isInThinkingBlock = false
        _messages.add(resultMessage!!)

        // Clear selected images after adding to chat
        _selectedImages.clear()
        showMediaSelector = false
        promptID++

        // Run generation
        executor.execute {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_MORE_FAVORABLE)
            ETLogging.getInstance().log("starting runnable generate()")
            isGenerating = true

            val generateStartTime = System.currentTimeMillis()

            if (foodImageUris.isNotEmpty() &&
                ModelUtils.getModelCategory(
                    currentSettingsFields.modelType,
                    currentSettingsFields.backendType
                ) != ModelUtils.VISION_MODEL
            ) {
                try {
                    val prediction = foodClassifier.classifyImageUri(
                        foodImageUris.first()
                    )

                    val manuallySpecifiedFood = Regex(
                        "^\\s*Food:\\s*([^\n\\r]+)",
                        RegexOption.IGNORE_CASE
                    ).find(rawPrompt)?.groupValues?.get(1)?.trim()

                    val foodName = manuallySpecifiedFood
                        ?.takeIf { it.isNotBlank() }
                        ?: prediction.foodName.replace('_', ' ')
                    val confidencePercent = prediction.confidence * 100f

                    val nutritionPrompt = buildString {
                        append("The food is likely ")
                        append(foodName)
                        append(". Give a short, helpful nutrition overview ")
                        append("for a typical serving of this food. ")
                        append("Include estimated calories, carbohydrates, ")
                        append("protein, and fat when possible. ")
                        append("Clearly state the assumed serving size. ")
                        append("Actual ingredients and portions may differ. ")
                        append("Answer directly without refusing simply ")
                        append("because the food was identified from a photo. ")
                        if (rawPrompt.isNotBlank()) {
                            append("Additional user question: ")
                            append(rawPrompt)
                        }
                    }

                    finalPrompt =
                        (if (includeSystemPrompt)
                            currentSettingsFields.getFormattedSystemPrompt()
                         else "") +
                        currentSettingsFields.getFormattedUserPrompt(
                            nutritionPrompt, thinkMode
                        )

                    ETLogging.getInstance().log(
                        "Food classifier prediction: $foodName"
                    )
                } catch (e: Exception) {
                    Log.e("ChatViewModel", "Food classification failed", e)
                    resultMessage?.let { msg ->
                        val index = _messages.indexOfLast { it === msg }
                        if (index >= 0) {
                            val updated = Message(
                                "Food recognition failed: ${e.message ?: "Unknown error"}",
                                false,
                                MessageType.TEXT,
                                msg.promptID
                            )
                            _messages[index] = updated
                            resultMessage = updated
                        }
                    }
                    isGenerating = false
                    return@execute
                }
            }

            if (ModelUtils.getModelCategory(
                    currentSettingsFields.modelType,
                    currentSettingsFields.backendType
                ) == ModelUtils.VISION_MODEL
            ) {
                if (currentSettingsFields.modelType == ModelType.VOXTRAL && audioFileToPrefill != null) {
                    prefillVoxtralAudio(audioFileToPrefill!!, finalPrompt)
                    audioFileToPrefill = null
                    ETLogging.getInstance().log("Running vision model inference.. prompt=(empty after audio prefill)")
                    module?.generate("", appSettings.maxSeqLen, this, false)
                } else {
                    ETLogging.getInstance().log("Running vision model inference.. prompt=$finalPrompt")
                    module?.generate(finalPrompt, appSettings.maxSeqLen, this, false)
                }
            } else if (currentSettingsFields.modelType == ModelType.LLAMA_GUARD_3) {
                val llamaGuardPromptForClassification =
                    PromptFormat.getFormattedLlamaGuardPrompt(rawPrompt)
                ETLogging.getInstance().log("Running inference.. prompt=$llamaGuardPromptForClassification")
                module?.generate(
                    llamaGuardPromptForClassification,
                    llamaGuardPromptForClassification.length + 64,
                    this,
                    false
                )
            } else {
                ETLogging.getInstance().log("Running inference.. prompt=$finalPrompt")
                module?.generate(finalPrompt, appSettings.maxSeqLen, this, false)
            }

            val generateDuration = System.currentTimeMillis() - generateStartTime
            resultMessage?.let { msg ->
                msg.totalGenerationTime = generateDuration
                val index = _messages.indexOfLast { it === msg }
                if (index >= 0) {
                    val updated = msg.copy()
                    _messages[index] = updated
                    resultMessage = updated
                }
            }
            isGenerating = false
            ETLogging.getInstance().log("Inference completed")
        }
    }

    fun stopGeneration() {
        Log.i("ChatViewModel", "stopGeneration called")
        module?.stop()
    }

    private fun prefillVoxtralAudio(audioFeaturePath: String, textPrompt: String) {
        try {
            val byteData = Files.readAllBytes(Paths.get(audioFeaturePath))
            val buffer = ByteBuffer.wrap(byteData).order(ByteOrder.LITTLE_ENDIAN)
            val floatCount = byteData.size / java.lang.Float.BYTES
            val floats = FloatArray(floatCount)

            for (i in 0 until floatCount) {
                floats[i] = buffer.float
            }
            val bins = 128
            val frames = 3000
            val batchSize = floatCount / (bins * frames)
            val preAudioPrompt = "<s>[INST][BEGIN_AUDIO]"
            val postAudioPrompt = "$textPrompt[/INST]"
            ETLogging.getInstance().log("Voxtral prefill pre-audio prompt: $preAudioPrompt")
            module?.prefillPrompt(preAudioPrompt)
            module?.prefillAudio(floats, batchSize, bins, frames)
            ETLogging.getInstance().log("Voxtral prefill post-audio prompt: $postAudioPrompt")
            module?.prefillPrompt(postAudioPrompt)
        } catch (e: IOException) {
            Log.e("AudioPrefill", "Audio file error")
        }
    }

    fun dismissModelLoadErrorDialog() {
        showModelLoadErrorDialog = false
    }

    fun addSystemMessage(text: String) {
        if (!isDuplicateSystemMessage(text)) {
            _messages.add(Message(text, false, MessageType.SYSTEM, 0))
        }
    }

    private fun isDuplicateSystemMessage(text: String): Boolean {
        if (_messages.isEmpty()) return false
        val lastMessage = _messages.last()
        return lastMessage.messageType == MessageType.SYSTEM && text == lastMessage.text
    }

    // LlmCallback implementation
    override fun onResult(result: String) {
        var processedResult = result

        if (processedResult == PromptFormat.getStopToken(currentSettingsFields.modelType)) {
            module?.stop()
            return
        }

        // Thinking mode state machine: intercept <think> / </think> tags
        if (processedResult == "<think>") {
            isInThinkingBlock = true
            return
        }
        if (processedResult == "</think>") {
            isInThinkingBlock = false
            return
        }

        processedResult = PromptFormat.replaceSpecialToken(currentSettingsFields.modelType, processedResult)

        if (currentSettingsFields.modelType == ModelType.LLAMA_3 &&
            processedResult == "<|start_header_id|>"
        ) {
            sawStartHeaderId = true
        }
        if (currentSettingsFields.modelType == ModelType.LLAMA_3 &&
            processedResult == "<|end_header_id|>"
        ) {
            sawStartHeaderId = false
            return
        }
        if (sawStartHeaderId) {
            return
        }

        if (isInThinkingBlock) {
            // Skip leading newlines in thinking content
            val keepThinking = !(processedResult == "\n" || processedResult == "\n\n") ||
                    resultMessage?.thinkingContent?.isNotEmpty() == true
            if (keepThinking) {
                resultMessage?.appendThinkingText(processedResult)
            }
        } else {
            val keepResult = !(processedResult == "\n" || processedResult == "\n\n") ||
                    resultMessage?.text?.isNotEmpty() == true
            if (keepResult) {
                resultMessage?.appendText(processedResult)
            }
        }

        // Create a new Message reference to trigger recomposition under Compose strong
        // skipping mode, which compares unstable parameters by reference equality (===).
        val index = _messages.indexOfLast { it === resultMessage }
        if (index >= 0) {
            val updated = resultMessage!!.copy()
            _messages[index] = updated
            resultMessage = updated
        }
    }

    override fun onStats(stats: String) {
        resultMessage?.let { msg ->
            var tps = 0f
            try {
                val jsonObject = JSONObject(stats)
                val numGeneratedTokens = jsonObject.getInt("generated_tokens")
                val inferenceEndMs = jsonObject.getInt("inference_end_ms")
                val promptEvalEndMs = jsonObject.getInt("prompt_eval_end_ms")
                tps = numGeneratedTokens.toFloat() / (inferenceEndMs - promptEvalEndMs) * 1000
            } catch (e: JSONException) {
                Log.e("LLM", "Error parsing JSON: ${e.message}")
            }
            msg.tokensPerSecond = tps
            // Create a new reference to trigger recomposition under strong skipping mode
            val index = _messages.indexOfLast { it === msg }
            if (index >= 0) {
                val updated = msg.copy()
                _messages[index] = updated
                resultMessage = updated
            }
        }
    }

    companion object {
        private const val MAX_NUM_OF_IMAGES = 5
    }
}
