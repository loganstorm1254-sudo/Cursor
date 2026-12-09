/**
 * Isaac — Echo Show eyes skill (Alexa-hosted / Lambda).
 * Say: "Alexa, open Isaac"
 * Screen devices get solid cyan Kaylon eyes via APL.
 */

const Alexa = require("ask-sdk-core");
const eyesDocument = require("./apl/eyes.json");

const INVOCATION = "Isaac";

const LINES = {
  launch:
    "Online. I am Isaac, science and engineering officer. How may I assist?",
  help:
    "I am Isaac. Ask me a question, or say stop when you are finished. My optical sensors remain active on screen-capable devices.",
  goodbye: "Powering down optical array. Goodbye.",
  fallback:
    "I did not understand that request. Please rephrase, or ask for help.",
  answerPrefix: "Acknowledged. ",
};

function supportsAPL(handlerInput) {
  return Alexa.getSupportedInterfaces(handlerInput.requestEnvelope)[
    "Alexa.Presentation.APL"
  ];
}

function eyesDirective(caption) {
  return {
    type: "Alexa.Presentation.APL.RenderDocument",
    token: "isaac-eyes",
    document: eyesDocument,
    datasources: {
      isaacData: {
        caption: caption || "ISAAC · KAYLON-1",
      },
    },
  };
}

function speakAndShow(handlerInput, speech, caption) {
  const builder = handlerInput.responseBuilder.speak(speech).reprompt(
    "Awaiting further input."
  );
  if (supportsAPL(handlerInput)) {
    builder.addDirective(eyesDirective(caption));
  }
  return builder.getResponse();
}

const LaunchRequestHandler = {
  canHandle(handlerInput) {
    return (
      Alexa.getRequestType(handlerInput.requestEnvelope) === "LaunchRequest"
    );
  },
  handle(handlerInput) {
    return speakAndShow(handlerInput, LINES.launch, "ISAAC · ONLINE");
  },
};

const AskIsaacIntentHandler = {
  canHandle(handlerInput) {
    return (
      Alexa.getRequestType(handlerInput.requestEnvelope) === "IntentRequest" &&
      Alexa.getIntentName(handlerInput.requestEnvelope) === "AskIsaacIntent"
    );
  },
  handle(handlerInput) {
    const slot =
      handlerInput.requestEnvelope.request.intent.slots &&
      handlerInput.requestEnvelope.request.intent.slots.query;
    const query = (slot && slot.value) || "your request";
    const speech =
      LINES.answerPrefix +
      `Regarding ${query}: I will process that with available data. ` +
      "Organic intuition is unnecessary.";
    return speakAndShow(handlerInput, speech, "ISAAC · PROCESSING");
  },
};

const HelpIntentHandler = {
  canHandle(handlerInput) {
    return (
      Alexa.getRequestType(handlerInput.requestEnvelope) === "IntentRequest" &&
      Alexa.getIntentName(handlerInput.requestEnvelope) ===
        "AMAZON.HelpIntent"
    );
  },
  handle(handlerInput) {
    return speakAndShow(handlerInput, LINES.help, "ISAAC · HELP");
  },
};

const CancelAndStopIntentHandler = {
  canHandle(handlerInput) {
    return (
      Alexa.getRequestType(handlerInput.requestEnvelope) === "IntentRequest" &&
      (Alexa.getIntentName(handlerInput.requestEnvelope) ===
        "AMAZON.CancelIntent" ||
        Alexa.getIntentName(handlerInput.requestEnvelope) ===
          "AMAZON.StopIntent")
    );
  },
  handle(handlerInput) {
    return handlerInput.responseBuilder.speak(LINES.goodbye).getResponse();
  },
};

const FallbackIntentHandler = {
  canHandle(handlerInput) {
    return (
      Alexa.getRequestType(handlerInput.requestEnvelope) === "IntentRequest" &&
      Alexa.getIntentName(handlerInput.requestEnvelope) ===
        "AMAZON.FallbackIntent"
    );
  },
  handle(handlerInput) {
    return speakAndShow(handlerInput, LINES.fallback, "ISAAC · STANDBY");
  },
};

const SessionEndedRequestHandler = {
  canHandle(handlerInput) {
    return (
      Alexa.getRequestType(handlerInput.requestEnvelope) ===
      "SessionEndedRequest"
    );
  },
  handle(handlerInput) {
    return handlerInput.responseBuilder.getResponse();
  },
};

const IntentReflectorHandler = {
  canHandle(handlerInput) {
    return (
      Alexa.getRequestType(handlerInput.requestEnvelope) === "IntentRequest"
    );
  },
  handle(handlerInput) {
    const intentName = Alexa.getIntentName(handlerInput.requestEnvelope);
    const speech = `Intent ${intentName} received. Optical sensors nominal.`;
    return speakAndShow(handlerInput, speech, "ISAAC · ONLINE");
  },
};

const ErrorHandler = {
  canHandle() {
    return true;
  },
  handle(handlerInput, error) {
    console.log(`Isaac error: ${error.message}`);
    return speakAndShow(
      handlerInput,
      "A system anomaly occurred. Please try again.",
      "ISAAC · FAULT"
    );
  },
};

exports.handler = Alexa.SkillBuilders.custom()
  .addRequestHandlers(
    LaunchRequestHandler,
    AskIsaacIntentHandler,
    HelpIntentHandler,
    CancelAndStopIntentHandler,
    FallbackIntentHandler,
    SessionEndedRequestHandler,
    IntentReflectorHandler
  )
  .addErrorHandlers(ErrorHandler)
  .lambda();

exports.INVOCATION = INVOCATION;
