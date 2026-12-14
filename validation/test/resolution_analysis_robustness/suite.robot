*** Settings ***
Library          OperatingSystem

*** Test Cases ***
X1 Deep Literal Nest Calling A Helper With An Unknown Name
    @{xs}    Create List    1    2    3    4    5    6    7    8    9    10    11    12
    FOR    ${a}    IN    @{xs}
        FOR    ${b}    IN    @{xs}
            FOR    ${c}    IN    @{xs}
                Run Unknown Step    ${c}
            END
        END
    END

X2 Unknown Name Through A Multi Step Chain
    ${raw}    Get Environment Variable    STEP_NAME
    ${trimmed}    Evaluate    $raw.strip()
    ${name}    Set Variable    ${trimmed}
    Run Keyword    ${name}

X3 Trivial Test Control
    Log    done

X4 Two Variable Loop Over An Unknown Or Empty Dictionary
    &{empty}    Create Dictionary
    FOR    ${k}    ${v}    IN    &{empty}
        Log    ${k}=${v}
    END
    ${raw}    Get Environment Variable    GROUPS_NAME
    &{groups}    Create Dictionary    a=${raw}
    FOR    ${k}    ${v}    IN    &{groups}
        Run Keyword    ${v}
    END

X5 Attribute Access And Condition On A Possibly None Result
    ${result}    Get Environment Variable    RESULT_NAME    ${None}
    ${status}    Evaluate    $result.status if $result is not None else None
    IF    $result is not None and $result.status == 'ok'
        Log    ok
    END
    ${flag}    Set Variable    ${False}
    IF    ${flag}
        Run Keyword    ${status}
    END

X6 Helper Without Steps Called In A Loop And A Condition
    FOR    ${i}    IN RANGE    3
        Empty Helper
    END
    IF    '${i}' == '2'
        Empty Helper
    END
    Run Keyword    ${i}


*** Keywords ***
Empty Helper
    No Operation

Run Unknown Step
    [Arguments]    ${value}
    ${name}    Get Environment Variable    STEP_NAME
    Run Keyword    ${name}    ${value}
