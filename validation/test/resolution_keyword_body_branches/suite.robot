*** Settings ***
Library          Collections
Library          stub_lib.py
Resource         helper.resource

*** Test Cases ***
Z01 Log Then Continue In The Guard Body
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z01a Assignment Then Continue In The Guard Body
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            ${tmp}    Set Variable    1
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z01b Log Without Continue In The Guard Body
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
        END
        Run Keyword    ${name}
    END

Z02 User Keyword Then Continue In The Guard Body
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Step Blue
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z02a Comment Then Continue In The Guard Body
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            # only a comment
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z02b Only Continue In The Guard Body
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z03 Two Logs Then Continue In The Guard Body
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    one
            Log    two
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z03a Four Logs Then Continue In The Guard Body
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    one
            Log    two
            Log    three
            Log    four
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z03b Zero Statements Before Continue In The Guard Body
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z04 Dead Log After Continue In The Guard Body
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            CONTINUE
            Log    dead
        END
        Run Keyword    ${name}
    END

Z04a Log Around Continue In The Guard Body
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
            CONTINUE
            Log    dead
        END
        Run Keyword    ${name}
    END

Z04b Log Only In The Guard Body Of Two Statements
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
            Log    dead
        END
        Run Keyword    ${name}
    END

Z05 Guard Then Three Assignments Before The Call
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
            CONTINUE
        END
        ${a}    Set Variable    1
        ${b}    Set Variable    2
        ${c}    Set Variable    3
        Run Keyword    ${name}
    END

Z05a Three Assignments Then Guard Before The Call
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        ${a}    Set Variable    1
        ${b}    Set Variable    2
        ${c}    Set Variable    3
        IF    not $flag
            Log    skipped
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z05b Three Assignments Without A Guard Before The Call
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        ${a}    Set Variable    1
        ${b}    Set Variable    2
        ${c}    Set Variable    3
        Run Keyword    ${name}
    END

Z06 Inline If With Continue
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag    CONTINUE
        Run Keyword    ${name}
    END

Z06a Old Continue For Loop If Keyword
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        Continue For Loop If    not $flag
        Run Keyword    ${name}
    END

Z06b Inline If With Log
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag    Log    skipped
        Run Keyword    ${name}
    END

Z07 Continue For Loop In A Block After A Log
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
            Continue For Loop
        END
        Run Keyword    ${name}
    END

Z07a Exit For Loop If After A Log
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        Log    checking
        Exit For Loop If    not $flag
        Run Keyword    ${name}
    END

Z07b Log Then Nothing After A Log
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        Log    checking
        Log    skipped
        Run Keyword    ${name}
    END

Z08 Continue In The Else Branch Of The Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    $flag
            Log    ok
        ELSE
            Log    skipped
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z08a Continue In An Else If Branch Of The Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    $flag
            Log    ok
        ELSE IF    not $flag
            Log    skipped
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z08b Logs In Both Branches Of The Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    $flag
            Log    ok
        ELSE
            Log    skipped
        END
        Run Keyword    ${name}
    END

Z09 Continue In A Nested If After A Log
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    True
            IF    not $flag
                Log    skipped
                CONTINUE
            END
        END
        Run Keyword    ${name}
    END

Z09a Continue First In A Nested If
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    True
            IF    not $flag
                CONTINUE
            END
        END
        Run Keyword    ${name}
    END

Z09b Log In A Nested If
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    True
            IF    not $flag
                Log    skipped
            END
        END
        Run Keyword    ${name}
    END

Z10 Continue In A Try Block After A Log
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        TRY
            Log    skipped
            CONTINUE
        EXCEPT
            Log    failed
        END
        Run Keyword    ${name}
    END

Z10a Continue In An Inner Loop After A Log
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        FOR    ${i}    IN RANGE    1
            IF    not $flag
                Log    skipped
                CONTINUE
            END
        END
        Run Keyword    ${name}
    END

Z10b Try Block With A Log Only
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        TRY
            Log    skipped
        EXCEPT
            Log    failed
        END
        Run Keyword    ${name}
    END

Z11 Flag From A User Keyword Then Log And Continue
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Read Flag
        IF    not $flag
            Log    skipped
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z11a Flag From A User Keyword Then Continue
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Read Flag
        IF    not $flag
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z11b Flag From A User Keyword With A Log Only
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Read Flag
        IF    not $flag
            Log    skipped
        END
        Run Keyword    ${name}
    END

Z12 Guard Before The Name Assignment After A Log
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
            CONTINUE
        END
        ${name}    Set Variable    ${step}[keyword]
        Run Keyword    ${name}
    END

Z12a Guard Between Two Assignments Of The Name
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
            CONTINUE
        END
        ${name}    Set Variable    ${step}[keyword]
        Run Keyword    ${name}
    END

Z12b Name Assigned After A Log Only Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
        END
        ${name}    Set Variable    ${step}[keyword]
        Run Keyword    ${name}
    END

Z13 Guard After The Call With A Log First
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        Run Keyword    ${name}
        IF    not $flag
            Log    skipped
            CONTINUE
        END
    END

Z13a Guard After The Call With Continue Only
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        Run Keyword    ${name}
        IF    not $flag
            CONTINUE
        END
    END

Z13b Log Guard After The Call
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        Run Keyword    ${name}
        IF    not $flag
            Log    skipped
        END
    END

Z14 Name By Evaluate Then Log And Continue
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Evaluate    $step.get('keyword', '')
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z14a Name By Evaluate Then Continue
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Evaluate    $step.get('keyword', '')
        ${flag}    Stub Flag
        IF    not $flag
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z14b Name By Evaluate With A Log Only Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Evaluate    $step.get('keyword', '')
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
        END
        Run Keyword    ${name}
    END

Z15 Branch Call After A Log And Continue Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
            CONTINUE
        END
        IF    True
            ${out}    Run Keyword    ${name}
        ELSE
            Run Keyword    ${name}
        END
    END

Z15a Branch Call After A Continue Only Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            CONTINUE
        END
        IF    True
            ${out}    Run Keyword    ${name}
        ELSE
            Run Keyword    ${name}
        END
    END

Z15b Branch Call After A Log Only Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
        END
        IF    True
            ${out}    Run Keyword    ${name}
        ELSE
            Run Keyword    ${name}
        END
    END

Z16 Enumerate Loop With A Log And Continue Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${i}    ${step}    IN ENUMERATE    @{steps}    start=1
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z16a Enumerate Loop With A Continue Only Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${i}    ${step}    IN ENUMERATE    @{steps}    start=1
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z16b Enumerate Loop With A Log Only Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${i}    ${step}    IN ENUMERATE    @{steps}    start=1
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
        END
        Run Keyword    ${name}
    END

Z17 Name Initialised Before The Loop With A Log And Continue Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${name}    Set Variable    ${EMPTY}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z17a Name Initialised Before The Loop With A Continue Only Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${name}    Set Variable    ${EMPTY}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            CONTINUE
        END
        Run Keyword    ${name}
    END

Z17b Name Initialised Before The Loop With A Log Only Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${name}    Set Variable    ${EMPTY}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
        END
        Run Keyword    ${name}
    END

*** Keywords ***
Step Red
    No Operation

Step Blue
    No Operation

Read Flag
    RETURN    ${True}
