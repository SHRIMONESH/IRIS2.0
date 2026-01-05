"""
Groq API Client for Brain 2 - Communication & Intelligence Layer
Replaces Gemini API integration
"""

import os
from groq import Groq
from typing import Optional, Dict, Any, List
import asyncio
from functools import lru_cache

class GroqClient:
    """Groq LLM client for real-time hazard analysis and communication."""
    
    def __init__(self, api_key: Optional[str] = None):
        self.api_key = api_key or os.getenv("GROQ_API_KEY", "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")
        self.client = Groq(api_key=self.api_key)
        self.model = "llama-3.1-70b-versatile"  # Fast, high-quality model
        self.fast_model = "llama-3.1-8b-instant"  # Ultra-low latency for quick responses
        
    def analyze_hazard(self, detection_context: Dict[str, Any]) -> str:
        """
        Perform analytical reasoning on detected objects for hazard assessment.
        Returns concise, actionable safety alerts.
        """
        system_prompt = """You are a real-time hazard analysis system for visually impaired users.
Your ONLY job is to analyze detected objects and provide SHORT, ACTIONABLE safety alerts.

RULES:
1. NEVER describe objects - only analyze DANGER and RISK
2. Output MUST be under 10 words
3. Focus on: collision risk, distance urgency, movement direction
4. Use commands: "Stop", "Slow down", "Move left/right", "Caution"
5. If no immediate danger, respond with "Clear" or stay silent

Examples of GOOD responses:
- "Stop. Wall ahead."
- "Vehicle right. Wait."
- "Steps ahead. Slow down."
- "Pole left. Move right."
- "Clear."

Examples of BAD responses (NEVER do this):
- "I can see a car approaching from your right side"
- "There appears to be a wall in front of you"
"""
        
        user_prompt = f"""Analyze hazards from this detection data:
Objects: {detection_context.get('objects', [])}
Positions: {detection_context.get('positions', [])}
Distances: {detection_context.get('distances', [])}
Movement: {detection_context.get('movement_vectors', [])}
User direction: {detection_context.get('user_direction', 'forward')}

Provide safety alert:"""

        try:
            response = self.client.chat.completions.create(
                model=self.fast_model,  # Use fastest model for real-time
                messages=[
                    {"role": "system", "content": system_prompt},
                    {"role": "user", "content": user_prompt}
                ],
                max_tokens=30,
                temperature=0.1,  # Low temperature for consistent safety responses
            )
            return response.choices[0].message.content.strip()
        except Exception as e:
            return "System error. Proceed with caution."
    
    def process_user_query(self, query: str, context: Optional[Dict[str, Any]] = None) -> str:
        """
        Handle two-way communication - user voice/text queries.
        Returns context-aware, concise responses.
        """
        system_prompt = """You are an AI assistant for a visually impaired user navigating the real world.
Keep responses SHORT (under 20 words), CLEAR, and HELPFUL.
Speak naturally but concisely. Prioritize safety information.
If asked about surroundings, use the provided context."""

        context_info = ""
        if context:
            context_info = f"\nCurrent environment: {context}"
        
        try:
            response = self.client.chat.completions.create(
                model=self.model,
                messages=[
                    {"role": "system", "content": system_prompt},
                    {"role": "user", "content": f"{query}{context_info}"}
                ],
                max_tokens=50,
                temperature=0.7,
            )
            return response.choices[0].message.content.strip()
        except Exception as e:
            return "Sorry, I couldn't process that. Please try again."
    
    async def analyze_hazard_async(self, detection_context: Dict[str, Any]) -> str:
        """Async version of hazard analysis for non-blocking operation."""
        loop = asyncio.get_event_loop()
        return await loop.run_in_executor(None, self.analyze_hazard, detection_context)
    
    async def process_user_query_async(self, query: str, context: Optional[Dict[str, Any]] = None) -> str:
        """Async version of user query processing."""
        loop = asyncio.get_event_loop()
        return await loop.run_in_executor(None, self.process_user_query, query, context)


# Singleton instance
_groq_client: Optional[GroqClient] = None

def get_groq_client() -> GroqClient:
    """Get or create singleton Groq client instance."""
    global _groq_client
    if _groq_client is None:
        _groq_client = GroqClient()
    return _groq_client
