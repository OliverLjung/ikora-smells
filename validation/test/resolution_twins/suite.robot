*** Settings ***
Library          Collections
Library          OperatingSystem
Library          stub_lib.py
Resource         helpers.resource

*** Test Cases ***
T16a Method Upper In Name Inside Loop
    FOR    ${w}    IN    p_Red    p_Blue
        Run Keyword    Step ${w.replace('p_', '')}
    END

T16b Method In Name Built In Other File And Returned
    ${name}    Build Name With Method    p_Green
    Run Keyword And Return Status    ${name}

T16c Method In Name Through Retry Wrapper
    ${w}    Set Variable    zz_Blue
    Wait Until Keyword Succeeds    2x    1s    Step ${w.replace('zz_', '')}

T17a Suite Variable Kept After Runtime Value In Branch
    Set Suite Variable    ${T_TARGET}    Step Green
    ${n}    Evaluate    random.random()    modules=random
    IF    ${n} > 2
        Log    never
    END
    Run Keyword    ${T_TARGET}

T17b Argument Kept After Runtime Library Value In Other File
    Call After Runtime Library Value    Step Red
    Call After Runtime Library Value    Step Blue

T17c Loop Item Kept After Runtime Value Through Status Wrapper
    FOR    ${color}    IN    Red    Green
        ${noise}    Stub Text
        ${ok}    Run Keyword And Return Status    Step ${color}
    END

T17d Name Kept After Runtime Value In Try
    ${name}    Set Variable    Step Blue
    TRY
        ${noise}    Get Environment Variable    R13_UNSET    fallback
    EXCEPT
        Log    failed
    END
    Run Keyword    ${name}

T17e Name Kept After Runtime Value In While
    ${name}    Set Variable    Step Red
    WHILE    True    limit=2    on_limit=pass
        ${noise}    Stub Text
    END
    Run Keyword    ${name}

T17f Argument Kept After Unresolvable Keyword In Other File
    Call After Unresolvable Keyword    Step Green

T17g Returned Name Kept Through Run Keywords
    ${a}    Pick Name    Red
    ${b}    Pick Name    Blue
    Run Keywords    ${a}    AND    ${b}

T17h Global Name Kept At Depth Three
    Set Global Variable    ${T_GLOBAL_TARGET}    Step Blue
    Level Two    ${T_GLOBAL_TARGET}

T18a Created Bag Returned From Other File
    ${bag}    Make Bag
    Run Keyword And Ignore Error    ${bag}[0][target]

T18b Created Names In Created Dict Looped Via Wrapper
    ${names}    Create List    Green    Red
    ${holder}    Create Dictionary    names=${names}
    FOR    ${c}    IN    @{holder}[names]
        Wait Until Keyword Succeeds    2x    1s    Step ${c}
    END

T18c Two Level Created Dicts
    ${inner}    Create Dictionary    b=Step Red
    ${outer}    Create Dictionary    a=${inner}
    Run Keyword    ${outer}[a][b]

T19a Evaluate On Runtime Input Then Name Assigned Before
    ${raw}    Stub Text
    ${name}    Set Variable    Step Green
    ${up}    Evaluate    $raw.upper()
    Run Keyword    ${name}

T19b Evaluate On Runtime Input Then Name Assigned After
    ${raw}    Stub Parts
    ${rest}    Evaluate    $raw[1:]
    ${name}    Set Variable    Step Blue
    Run Keyword    ${name}    @{rest}

T19c Evaluate On Runtime Input In Other File
    Call After Evaluate On Runtime Input    Step Red
    Call After Evaluate On Runtime Input    Step Blue

T19d Evaluate On Runtime Input In Loop Through Wrapper
    FOR    ${color}    IN    Red    Blue
        ${raw}    Get Environment Variable    R13_UNSET    fallback
        ${flag}    Evaluate    len($raw) > 3
        ${ok}    Run Keyword And Return Status    Step ${color}
    END

T19e Evaluate On Runtime Input In If Condition Only
    ${name}    Set Variable    Step Green
    ${raw}    Stub Text
    IF    $raw == 'x'
        Log    rare
    END
    Run Keyword    ${name}

T19f Inline Python Expression On Runtime Input
    ${name}    Set Variable    Step Red
    ${raw}    Stub Text
    ${size}    Set Variable    ${{ len($raw) }}
    Run Keyword    ${name}
