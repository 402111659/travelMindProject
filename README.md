# 🌍 TravelMind AI

An AI travel planner with a live map that builds budget-friendly trips from real places.

## The problem it solves

- Planning a trip means jumping between maps, reviews, blogs and spreadsheets
- It's hard to know what a trip will really cost until you've overspent
- Most AI planners invent places or ignore your budget

**TravelMind fixes this:** one map, real places, and an AI plan that stays inside your budget.

## Features

- Live map with real restaurants, attractions and hotels
- AI trip plans (Google Gemini)
- Budget tracking in rand
- Chat assistant that edits your trip
- Stop-to-stop navigation with spoken turn-by-turn directions
- Built-in places for the whole Western Cape
- Weather, share links, PDF export, profiles, admin page

## Tech stack

- **Frontend:** Angular 22, TypeScript, MapLibre GL, three.js
- **Backend:** Java 21, Spring Boot 4, Spring Security (JWT)
- **Database:** PostgreSQL 16 (Docker)
- **AI:** Google Gemini (free tier)
- **Map data:** OpenStreetMap, OpenFreeMap, OSRM, Open-Meteo

## How to run

1. Install Java 21+, Maven, Node.js 22+ and Docker Desktop (keep Docker open).
2. Get a free Gemini key at [aistudio.google.com/apikey](https://aistudio.google.com/apikey).
3. Start the database:
   ```powershell
   docker compose up db
   ```
4. In a new PowerShell window, start the backend:
   ```powershell
   cd backend
   $env:GEMINI_API_KEY = "paste-your-gemini-key-here"
   mvn spring-boot:run
   ```
5. In a third window, start the frontend:
   ```powershell
   cd frontend
   npm install
   npm start
   ```
6. Open **http://localhost:4200**.

> ⚠️ Never commit your real Gemini key to GitHub.
