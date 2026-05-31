# StegoVault - Android Secure Vault Application

A sophisticated Android application that combines **steganography**, **cryptography**, and **secure file sharing** to create a hidden vault application with a calculator front-end. The app supports dual vault modes: a real vault and a decoy vault accessible via different PIN codes.

## 🎯 Key Features

- **Dual Vault System**: Real and decoy vaults with different PIN codes
- **AES-256 GCM Encryption**: Military-grade encryption for all files
- **Steganography**: Hide encrypted data inside images using LSB (Least Significant Bit) technique
- **AI-Powered Texture Synthesis**: Generate synthetic cover images using TensorFlow Lite (StyleGAN3)
- **Wi-Fi Direct File Sharing**: Secure peer-to-peer file transfer between devices
- **Shamir's Secret Sharing**: Secret splitting for enhanced key management (n-of-k scheme)
- **Calculator Disguise**: Front-end appears as a regular calculator app
- **File Management**: Upload, download, encrypt, decrypt, and organize files

## 🛠️ Technology Stack

- **Language**: Java 11
- **Android SDK**: Target 34 (API 34), Min 24 (Android 7.0)
- **Build System**: Gradle with Kotlin DSL
- **Key Libraries**:
  - Room Database (local data persistence)
  - AndroidX Material (UI components)
  - TensorFlow Lite 2.16.1 (AI texture synthesis)
  - FileProvider (secure file sharing)

## 📋 Prerequisites

- **Android Studio** (latest version recommended)
- **Java Development Kit (JDK)** 11 or higher
- **Android SDK** with API 34 installed
- **Gradle** 8.0+ (included with Android Studio)
- **Android Device/Emulator** running Android 7.0 (API 24) or higher

## 🚀 Setup Instructions

### 1. Clone the Repository

```bash
git clone <repository-url>
cd NeuroVault
```

### 2. Configure Android SDK Path

Ensure the Android SDK path is correctly set in `local.properties`:

```properties
sdk.dir=C:\Users\<YourUsername>\AppData\Local\Android\Sdk
```

If not present, create the file in the project root.

### 3. Install Dependencies

```bash
./gradlew clean
```

Or on Windows:

```bash
gradlew.bat clean
```

## 🏗️ Building the Project

### Build Debug APK

```bash
./gradlew assembleDebug
```

The APK will be generated at: `app/build/outputs/apk/debug/app-debug.apk`

### Build Release APK

```bash
./gradlew assembleRelease
```

### Build + Install (Fast)

Use the predefined task:

```bash
./gradlew assembleDebug && adb install -r -d app/build/outputs/apk/debug/app-debug.apk
```

Or use VS Code task: **Build + Install Debug (fast)**

## 📱 Running the Application

### Using Android Studio

1. Open the project in Android Studio
2. Connect an Android device or start an emulator
3. Click **Run** or press `Shift + F10`

### Using ADB (Command Line)

```bash
# Install the debug APK
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Launch the app
adb shell am start -n com.example.stegovaultmp/.ui.MainActivity
```

## 📁 Project Structure

```
app/src/main/java/com/example/stegovaultmp/
├── ui/                          # UI Layer (Activities & Adapters)
│   ├── MainActivity.java         # Calculator + Vault PIN entry
│   ├── VaultActivity.java        # Main vault (file management)
│   ├── DecoyActivity.java        # Decoy vault
│   ├── TrustRingActivity.java    # Wi-Fi Direct file sharing
│   ├── ReceivedFilesActivity.java
│   ├── TrustSendFilesActivity.java
│   ├── SplitKeyFilesActivity.java
│   ├── RecoverKeyActivity.java
│   ├── ShareActivity.java
│   └── FileAdapter.java
│
├── crypto/                       # Encryption & Key Management
│   ├── CryptoManager.java        # AES-256 GCM encryption
│   └── SecretSharing.java        # Shamir's Secret Sharing
│
├── ai/                           # AI & Steganography
│   ├── StegoHelper.java          # LSB steganography
│   ├── TextureSynthesizer.java   # AI texture generation
│   └── TFLiteManager.java        # TensorFlow Lite inference
│
└── network/                      # Wi-Fi P2P Sharing
    ├── WiFiDirectService.java
    └── FileTransferManager.java
```

## 🔐 Security Features

- **AES-256 GCM**: Advanced Encryption Standard with Galois/Counter Mode
- **LSB Steganography**: Hide data in least significant bits of images
- **Secret Sharing**: Distribute encryption keys using Shamir's scheme
- **Secure File Sharing**: Wi-Fi Direct peer-to-peer transfer
- **Dual Authentication**: Multiple PIN codes for different vault access levels

## 🧪 Testing

Run unit tests:

```bash
./gradlew test
```

Run instrumented tests on device:

```bash
./gradlew connectedAndroidTest
```

## 📚 Key Classes Overview

| Class | Purpose |
|-------|---------|
| `CryptoManager` | Handles AES-256 GCM encryption/decryption |
| `StegoHelper` | Implements LSB steganography for image hiding |
| `TextureSynthesizer` | Generates synthetic cover images using AI |
| `SecretSharing` | Implements Shamir's Secret Sharing scheme |
| `WiFiDirectService` | Manages Wi-Fi Direct peer connections |
| `MainActivity` | Calculator UI and vault PIN entry |
| `VaultActivity` | Main file management and encryption interface |

## 🐛 Troubleshooting

### Build Issues

- **Gradle sync fails**: Run `./gradlew clean` and resync
- **Missing SDK**: Install API 34 via SDK Manager
- **ADB not found**: Verify Android SDK path in `local.properties`

### Runtime Issues

- **App crashes on startup**: Check Android manifest permissions
- **File access denied**: Verify file permissions and storage settings
- **Wi-Fi Direct not working**: Ensure both devices are on same Wi-Fi network

## 📖 Documentation

For detailed information, see:
- [PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md) - Comprehensive project documentation

## 🤝 Contributing

Contributions are welcome! Please ensure code follows project conventions and all tests pass before submitting pull requests.

## 📄 License

[Add your license information here]

## 👨‍💻 Author

[Add author information here]

---

**⚠️ Security Notice**: This application handles sensitive data. Use only for authorized purposes and test thoroughly before production deployment.
