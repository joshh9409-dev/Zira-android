using UnityEngine;

/// <summary>
/// Drives Zira's basic lifelike behaviour on a rigged 3D character.
/// Attach to the root GameObject named "ZiraController" so Android can call:
/// UnitySendMessage("ZiraController", "SetState", "speaking");
/// </summary>
public class ZiraController : MonoBehaviour
{
    public enum ZiraState { Idle, Listening, Thinking, Speaking, Attending }

    [Header("Character References")]
    [SerializeField] private SkinnedMeshRenderer faceMesh;
    [SerializeField] private Animator bodyAnimator;
    [SerializeField] private Transform chestBone;
    [SerializeField] private Transform headBone;
    [SerializeField] private AudioSource voiceSource;

    [Header("Face Blendshape Indices")]
    [SerializeField] private int blinkLeftIndex = 0;
    [SerializeField] private int blinkRightIndex = 1;
    [SerializeField] private int smileIndex = 2;
    [SerializeField] private int browRaiseIndex = 3;
    [SerializeField] private int mouthOpenIndex = 4;

    [Header("Motion Tuning")]
    [SerializeField, Range(0.1f, 3f)] private float breathingSpeed = 1.6f;
    [SerializeField, Range(0f, 4f)] private float breathingAngle = 1.2f;
    [SerializeField, Range(0.5f, 10f)] private float expressionSmoothing = 4f;
    [SerializeField, Range(0.05f, 0.5f)] private float blinkDuration = 0.22f;
    [SerializeField] private Vector2 blinkInterval = new Vector2(2.5f, 6f);
    [SerializeField, Range(0f, 100f)] private float mouthSensitivity = 180f;

    private ZiraState currentState = ZiraState.Idle;
    private float nextBlinkTime;
    private float blinkTimer = -1f;
    private float targetSmile = 5f;
    private float targetBrow;
    private float targetMouth;
    private float currentMouth;
    private Quaternion chestBaseLocalRotation;
    private Quaternion headBaseLocalRotation;
    private bool hasChest;
    private bool hasHead;

    private static readonly int IsListening = Animator.StringToHash("IsListening");
    private static readonly int IsThinking = Animator.StringToHash("IsThinking");
    private static readonly int IsSpeaking = Animator.StringToHash("IsSpeaking");
    private static readonly int IsAttending = Animator.StringToHash("IsAttending");

    private void Awake()
    {
        if (chestBone != null)
        {
            chestBaseLocalRotation = chestBone.localRotation;
            hasChest = true;
        }

        if (headBone != null)
        {
            headBaseLocalRotation = headBone.localRotation;
            hasHead = true;
        }

        ScheduleNextBlink();
    }

    /// <summary>
    /// State names: idle, listening, thinking, speaking, attending.
    /// Safe to call from UnitySendMessage.
    /// </summary>
    public void SetState(string state)
    {
        if (!System.Enum.TryParse(state, true, out currentState))
            currentState = ZiraState.Idle;

        if (bodyAnimator != null)
        {
            bodyAnimator.SetBool(IsListening, currentState == ZiraState.Listening);
            bodyAnimator.SetBool(IsThinking, currentState == ZiraState.Thinking);
            bodyAnimator.SetBool(IsSpeaking, currentState == ZiraState.Speaking);
            bodyAnimator.SetBool(IsAttending, currentState == ZiraState.Attending);
        }

        switch (currentState)
        {
            case ZiraState.Listening:
                targetSmile = 15f;
                targetBrow = 30f;
                break;
            case ZiraState.Thinking:
                targetSmile = 3f;
                targetBrow = 15f;
                break;
            case ZiraState.Speaking:
                targetSmile = 18f;
                targetBrow = 8f;
                break;
            case ZiraState.Attending:
                targetSmile = 8f;
                targetBrow = 12f;
                break;
            default:
                targetSmile = 5f;
                targetBrow = 0f;
                break;
        }
    }

    private void Update()
    {
        if (Time.time >= nextBlinkTime && blinkTimer < 0f)
        {
            blinkTimer = 0f;
            ScheduleNextBlink();
        }

        UpdateVoiceMouth();
    }

    private void LateUpdate()
    {
        ApplyBreathing();
        ApplyBlink();
        ApplyExpressions();
        ApplyMouth();
    }

    private void ApplyBreathing()
    {
        if (!hasChest) return;

        // Apply a small additive offset to the animator's current pose.
        // This avoids resetting the chest to its startup pose every frame.
        float breath = Mathf.Sin(Time.time * breathingSpeed) * breathingAngle;
        chestBone.localRotation = chestBone.localRotation * Quaternion.Euler(breath, 0f, 0f);
    }

    private void ApplyBlink()
    {
        if (faceMesh == null) return;

        if (blinkTimer < 0f) return;

        blinkTimer += Time.deltaTime;
        float half = Mathf.Max(0.01f, blinkDuration * 0.5f);
        float weight = blinkTimer <= half
            ? Mathf.Lerp(0f, 100f, blinkTimer / half)
            : Mathf.Lerp(100f, 0f, (blinkTimer - half) / half);

        SetBlendshape(blinkLeftIndex, weight);
        SetBlendshape(blinkRightIndex, weight);

        if (blinkTimer >= blinkDuration)
        {
            SetBlendshape(blinkLeftIndex, 0f);
            SetBlendshape(blinkRightIndex, 0f);
            blinkTimer = -1f;
        }
    }

    private void ApplyExpressions()
    {
        if (faceMesh == null) return;

        float smile = GetBlendshape(smileIndex);
        float brow = GetBlendshape(browRaiseIndex);
        SetBlendshape(smileIndex, Mathf.Lerp(smile, targetSmile, Time.deltaTime * expressionSmoothing));
        SetBlendshape(browRaiseIndex, Mathf.Lerp(brow, targetBrow, Time.deltaTime * expressionSmoothing));
    }

    private void UpdateVoiceMouth()
    {
        if (currentState != ZiraState.Speaking || voiceSource == null || !voiceSource.isPlaying)
        {
            targetMouth = 0f;
            return;
        }

        // Lightweight amplitude-based mouth movement. For accurate phonemes/lip-sync,
        // replace this with a viseme track generated by the speech system.
        float[] samples = new float[64];
        voiceSource.GetOutputData(samples, 0);
        float sum = 0f;
        for (int i = 0; i < samples.Length; i++)
            sum += samples[i] * samples[i];

        float rms = Mathf.Sqrt(sum / samples.Length);
        targetMouth = Mathf.Clamp(rms * mouthSensitivity, 0f, 75f);
    }

    private void ApplyMouth()
    {
        if (faceMesh == null) return;

        currentMouth = Mathf.Lerp(currentMouth, targetMouth, Time.deltaTime * 12f);
        SetBlendshape(mouthOpenIndex, currentMouth);
    }

    private float GetBlendshape(int index)
    {
        if (faceMesh == null || faceMesh.sharedMesh == null) return 0f;
        if (index < 0 || index >= faceMesh.sharedMesh.blendShapeCount) return 0f;
        return faceMesh.GetBlendShapeWeight(index);
    }

    private void SetBlendshape(int index, float value)
    {
        if (faceMesh == null || faceMesh.sharedMesh == null) return;
        if (index < 0 || index >= faceMesh.sharedMesh.blendShapeCount) return;
        faceMesh.SetBlendShapeWeight(index, value);
    }

    private void ScheduleNextBlink()
    {
        float min = Mathf.Max(0.5f, blinkInterval.x);
        float max = Mathf.Max(min, blinkInterval.y);
        nextBlinkTime = Time.time + Random.Range(min, max);
    }
}
