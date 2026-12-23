using UnityEngine;

/// <summary>
/// Zira's expressive 3D character controller.
/// Attach to the character root named ZiraController. Existing state calls remain valid:
/// UnityPlayer.UnitySendMessage("ZiraController", "SetState", "speaking");
/// Emotion calls: UnityPlayer.UnitySendMessage("ZiraController", "SetEmotion", "curious");
/// Optional intensity calls: SetEmotionIntensity("happy:0.8");
/// </summary>
public class ZiraController : MonoBehaviour
{
    public enum ZiraState { Idle, Listening, Thinking, Speaking, Attending }
    public enum ZiraEmotion { Neutral, Happy, Curious, Concerned, Sad, Surprised, Confident, Playful, Empathetic, Focused }

    [Header("Character References")]
    [SerializeField] private SkinnedMeshRenderer faceMesh;
    [SerializeField] private Animator bodyAnimator;
    [SerializeField] private Transform chestBone;
    [SerializeField] private Transform headBone;
    [SerializeField] private AudioSource voiceSource;

    [Header("Blendshape Indices (assign to match your exported model)")]
    [SerializeField] private int blinkLeftIndex = 0;
    [SerializeField] private int blinkRightIndex = 1;
    [SerializeField] private int smileIndex = 2;
    [SerializeField] private int browRaiseIndex = 3;
    [SerializeField] private int mouthOpenIndex = 4;
    [SerializeField] private int browFurrowIndex = -1;
    [SerializeField] private int frownIndex = -1;
    [SerializeField] private int eyeSquintIndex = -1;
    [SerializeField] private int cheekRaiseIndex = -1;

    [Header("Motion Tuning")]
    [SerializeField, Range(0.1f, 3f)] private float breathingSpeed = 1.6f;
    [SerializeField, Range(0f, 4f)] private float breathingAngle = 1.2f;
    [SerializeField, Range(0.5f, 10f)] private float expressionSmoothing = 4f;
    [SerializeField, Range(0.05f, 0.5f)] private float blinkDuration = 0.22f;
    [SerializeField] private Vector2 blinkInterval = new Vector2(2.5f, 6f);
    [SerializeField, Range(0f, 100f)] private float mouthSensitivity = 180f;
    [SerializeField, Range(0f, 8f)] private float headMotionDegrees = 2.2f;

    private ZiraState currentState = ZiraState.Idle;
    private ZiraEmotion currentEmotion = ZiraEmotion.Neutral;
    private float emotionIntensity = 0.75f;
    private float nextBlinkTime;
    private float blinkTimer = -1f;
    private float targetSmile, targetBrow, targetFurrow, targetFrown, targetSquint, targetCheek;
    private float targetMouth, currentMouth;
    private Quaternion headBaseLocalRotation;
    private bool hasHead;

    private static readonly int IsListening = Animator.StringToHash("IsListening");
    private static readonly int IsThinking = Animator.StringToHash("IsThinking");
    private static readonly int IsSpeaking = Animator.StringToHash("IsSpeaking");
    private static readonly int IsAttending = Animator.StringToHash("IsAttending");

    private void Awake()
    {
        if (headBone != null) { headBaseLocalRotation = headBone.localRotation; hasHead = true; }
        ScheduleNextBlink();
        ApplyEmotionTargets();
    }

    public void SetState(string state)
    {
        if (!System.Enum.TryParse(state, true, out currentState)) currentState = ZiraState.Idle;
        if (bodyAnimator != null)
        {
            bodyAnimator.SetBool(IsListening, currentState == ZiraState.Listening);
            bodyAnimator.SetBool(IsThinking, currentState == ZiraState.Thinking);
            bodyAnimator.SetBool(IsSpeaking, currentState == ZiraState.Speaking);
            bodyAnimator.SetBool(IsAttending, currentState == ZiraState.Attending);
        }
        // State supplies a subtle default only. Explicit emotion remains the main expression.
        if (currentEmotion == ZiraEmotion.Neutral)
        {
            if (currentState == ZiraState.Listening) SetEmotion("curious");
            else if (currentState == ZiraState.Thinking) SetEmotion("focused");
            else if (currentState == ZiraState.Speaking) SetEmotion("confident");
            else if (currentState == ZiraState.Attending) SetEmotion("curious");
            else SetEmotion("neutral");
        }
    }

    public void SetEmotion(string emotion)
    {
        if (!System.Enum.TryParse(emotion, true, out currentEmotion)) currentEmotion = ZiraEmotion.Neutral;
        ApplyEmotionTargets();
    }

    /// <summary>Accepts values such as "happy:0.8" or "concerned:1" from Android.</summary>
    public void SetEmotionIntensity(string command)
    {
        if (string.IsNullOrWhiteSpace(command)) return;
        string[] parts = command.Split(':');
        SetEmotion(parts[0].Trim());
        if (parts.Length > 1 && float.TryParse(parts[1], System.Globalization.NumberStyles.Float,
            System.Globalization.CultureInfo.InvariantCulture, out float value))
        {
            emotionIntensity = Mathf.Clamp01(value);
            ApplyEmotionTargets();
        }
    }

    private void ApplyEmotionTargets()
    {
        float k = emotionIntensity;
        targetSmile = targetBrow = targetFurrow = targetFrown = targetSquint = targetCheek = 0f;
        switch (currentEmotion)
        {
            case ZiraEmotion.Happy:       targetSmile = 68*k; targetCheek = 42*k; targetBrow = 12*k; targetSquint = 8*k; break;
            case ZiraEmotion.Curious:     targetSmile = 18*k; targetBrow = 62*k; break;
            case ZiraEmotion.Concerned:   targetSmile = 0; targetBrow = 28*k; targetFurrow = 48*k; targetSquint = 12*k; break;
            case ZiraEmotion.Sad:         targetFrown = 58*k; targetBrow = 18*k; targetFurrow = 18*k; break;
            case ZiraEmotion.Surprised:   targetBrow = 82*k; targetMouth = 18*k; break;
            case ZiraEmotion.Confident:   targetSmile = 32*k; targetBrow = 8*k; targetSquint = 5*k; break;
            case ZiraEmotion.Playful:     targetSmile = 58*k; targetBrow = 38*k; targetSquint = 22*k; targetCheek = 28*k; break;
            case ZiraEmotion.Empathetic:  targetSmile = 22*k; targetBrow = 24*k; targetFurrow = 8*k; break;
            case ZiraEmotion.Focused:     targetSmile = 5*k; targetBrow = 18*k; targetFurrow = 12*k; targetSquint = 15*k; break;
            default:                      targetSmile = 5*k; break;
        }
    }

    private void Update()
    {
        if (Time.time >= nextBlinkTime && blinkTimer < 0f) { blinkTimer = 0f; ScheduleNextBlink(); }
        UpdateVoiceMouth();
    }

    private void LateUpdate()
    {
        ApplyBreathing(); ApplyBlink(); ApplyExpressions(); ApplyMouth(); ApplyHeadMotion();
    }

    private void ApplyBreathing()
    {
        if (chestBone == null) return;
        float breath = Mathf.Sin(Time.time * breathingSpeed) * breathingAngle;
        chestBone.localRotation = chestBone.localRotation * Quaternion.Euler(breath, 0f, 0f);
    }

    private void ApplyBlink()
    {
        if (faceMesh == null || blinkTimer < 0f) return;
        blinkTimer += Time.deltaTime;
        float half = Mathf.Max(0.01f, blinkDuration * 0.5f);
        float weight = blinkTimer <= half ? Mathf.Lerp(0f, 100f, blinkTimer / half)
            : Mathf.Lerp(100f, 0f, (blinkTimer - half) / half);
        SetBlendshape(blinkLeftIndex, weight); SetBlendshape(blinkRightIndex, weight);
        if (blinkTimer >= blinkDuration) { SetBlendshape(blinkLeftIndex, 0f); SetBlendshape(blinkRightIndex, 0f); blinkTimer = -1f; }
    }

    private void ApplyExpressions()
    {
        if (faceMesh == null) return;
        float t = Time.deltaTime * expressionSmoothing;
        SmoothBlendshape(smileIndex, targetSmile, t); SmoothBlendshape(browRaiseIndex, targetBrow, t);
        SmoothBlendshape(browFurrowIndex, targetFurrow, t); SmoothBlendshape(frownIndex, targetFrown, t);
        SmoothBlendshape(eyeSquintIndex, targetSquint, t); SmoothBlendshape(cheekRaiseIndex, targetCheek, t);
    }

    private void ApplyHeadMotion()
    {
        if (!hasHead) return;
        float listeningTilt = currentState == ZiraState.Listening ? 1.5f : 0f;
        float thinkingTilt = currentState == ZiraState.Thinking ? -1.2f : 0f;
        float gentleMotion = Mathf.Sin(Time.time * 0.7f) * headMotionDegrees;
        Quaternion offset = Quaternion.Euler(thinkingTilt + gentleMotion, 0f, listeningTilt + gentleMotion * 0.35f);
        headBone.localRotation = headBaseLocalRotation * offset;
    }

    private void UpdateVoiceMouth()
    {
        if (currentState != ZiraState.Speaking || voiceSource == null || !voiceSource.isPlaying) { targetMouth = 0f; return; }
        float[] samples = new float[64]; voiceSource.GetOutputData(samples, 0);
        float sum = 0f; for (int i = 0; i < samples.Length; i++) sum += samples[i] * samples[i];
        targetMouth = Mathf.Clamp(Mathf.Sqrt(sum / samples.Length) * mouthSensitivity, 0f, 75f);
    }

    private void ApplyMouth()
    {
        if (currentEmotion == ZiraEmotion.Surprised && currentState != ZiraState.Speaking) { /* retain surprise mouth target */ }
        else if (currentState != ZiraState.Speaking) targetMouth = 0f;
        currentMouth = Mathf.Lerp(currentMouth, targetMouth, Time.deltaTime * 12f);
        SetBlendshape(mouthOpenIndex, currentMouth);
    }

    private void SmoothBlendshape(int index, float target, float t)
    {
        if (index < 0) return;
        SetBlendshape(index, Mathf.Lerp(GetBlendshape(index), target, t));
    }
    private float GetBlendshape(int index)
    {
        if (faceMesh == null || faceMesh.sharedMesh == null || index < 0 || index >= faceMesh.sharedMesh.blendShapeCount) return 0f;
        return faceMesh.GetBlendShapeWeight(index);
    }
    private void SetBlendshape(int index, float value)
    {
        if (faceMesh == null || faceMesh.sharedMesh == null || index < 0 || index >= faceMesh.sharedMesh.blendShapeCount) return;
        faceMesh.SetBlendShapeWeight(index, value);
    }
    private void ScheduleNextBlink()
    {
        float min = Mathf.Max(0.5f, blinkInterval.x); float max = Mathf.Max(min, blinkInterval.y);
        nextBlinkTime = Time.time + Random.Range(min, max);
    }
}
