# AI Study Mentor - Project Specification

## 1. Project Overview

**Project Name:** AI Study Mentor
**Type:** Android Native Application
**Core Functionality:** An AI-powered study companion app that helps students learn through interactive Q&A sessions, practice quizzes, and personalized explanations based on their education level and learning preferences.

## 2. Technology Stack & Choices

### Framework & Language
- **Language:** Kotlin 1.9.20
- **Min SDK:** 26 (Android 8.0)
- **Target SDK:** 34 (Android 14)
- **Compile SDK:** 34

### Key Libraries/Dependencies
- **UI Framework:** Jetpack Compose (BOM 2023.10.01)
- **Navigation:** Navigation Compose 2.7.5
- **Database:** Room 2.6.1
- **Firebase:** Auth, Firestore, Storage, Analytics
- **Dependency Injection:** Hilt 2.48
- **Async Operations:** Kotlin Coroutines + Flow
- **Image Loading:** Coil 2.5.0
- **Preferences:** DataStore Preferences 1.0.0

### State Management Approach
- MVVM with ViewModels and StateFlow
- Repository pattern for data layer
- Single source of truth in ViewModels

### Architecture Pattern
- **Clean Architecture** with three layers:
  - **Presentation Layer:** Compose UI + ViewModels
  - **Domain Layer:** Use Cases + Domain Models
  - **Data Layer:** Repositories + Room Database + DataStore

## 3. Feature List

### Authentication
- User registration with email/password
- Login with email/password
- Forgot password flow
- Session persistence via DataStore

### Onboarding
- 3-step onboarding flow:
  1. Education level selection (Middle School, High School, University)
  2. Subject selection (10 subjects)
  3. Explanation style preference (Concise, Detailed, Step-by-Step)

### Q&A System
- Ask questions with optional subject tagging
- AI-generated answers with:
  - Detailed explanations
  - Step-by-step breakdowns
  - Key formulas/points
  - Common mistakes to avoid
  - Follow-up questions suggestions
- Save questions to personal library
- Mark favorites
- Search through saved questions

### Practice Quizzes
- AI-generated quizzes by subject
- Multiple-choice questions
- Immediate feedback with explanations
- Score tracking and XP rewards

### Gamification
- XP (Experience Points) system
- Level progression (1-10)
- Achievement system with 10 achievements
- Leaderboard (local/mock)

### Profile & Settings
- User profile with stats
- Edit display name
- Toggle dark mode
- Toggle gamification features
- Privacy settings
- Cache management

### Offline Support
- Local database for all data
- Question caching for faster responses
- Offline banner indicator

## 4. UI/UX Design Direction

### Overall Visual Style
- **Material Design 3** with custom theming
- Clean, modern, and student-friendly interface
- Rounded corners (12-16dp radius)
- Consistent spacing and padding (8/16/24dp grid)

### Color Scheme Direction
- **Primary:** Calm sky blue (#397FA8)
- **Primary container:** Pale blue (#E6F3FA)
- **Background:** White (#FFFFFF)
- **Secondary:** Muted blue-grey (#567A91)
- **Tertiary:** Soft teal (#4B8994)
- **Text:** Deep blue-charcoal (#1C2D39)
- **Subject Colors:** Muted subject accents that remain harmonious with the blue palette
- **Gamification:** Soft gold for XP and achievements; muted bronze, silver, and gold for levels
- Dark mode support with coordinated navy and blue tones

### Layout Approach
- **Bottom Navigation** with 4 tabs:
  - Home (Dashboard)
  - Library (Saved Q&A)
  - Quiz (Practice)
  - Profile (Settings)
- Card-based content display
- FAB for quick actions (Ask Question)
- Pull-to-refresh on lists

### Typography
- Material 3 typography scale
- Bold headings for sections
- Clear hierarchy between titles, body, and labels

### Icons
- Material Icons Extended
- Filled style for selected states
- Outlined style for unselected states
