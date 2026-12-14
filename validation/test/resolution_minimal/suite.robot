*** Settings ***
Library          Collections
Library          OperatingSystem
Library          String
Library          helper_lib.py
Variables        values.yaml

*** Test Cases ***
R16a Method Call In Keyword Name
    ${word}    Set Variable    x_Red
    Run Keyword    Step ${word.replace('x_', '')}

R16b Method Call With Variable Argument In Keyword Name
    ${cut}    Set Variable    x_
    ${word}    Set Variable    x_Blue
    Run Keyword    Step ${word.replace('${cut}', '')}

R16c Method Call Result Matched With Underscores
    ${word}    Set Variable    x_dark_green
    Run Keyword    Step ${word.replace('x_', '')}

R17a Library Return Value Erases Known Variable
    ${name}    Set Variable    Red
    ${other}    Get Environment Variable    R12_SAMPLE    fallback
    Run Keyword    Step ${name}

R17b Python Library Return Value Erases Known Variable
    ${name}    Set Variable    Blue
    ${other}    Helper Value
    Run Keyword    Step ${name}

R17c Nondeterministic Evaluate Erases Known Variable
    ${name}    Set Variable    Red
    ${other}    Evaluate    random.randint(1, 9)    modules=random
    Run Keyword    Step ${name}

R17d Unsupported Evaluate Erases Known Variable
    ${name}    Set Variable    Blue
    ${other}    Evaluate    $name.lower()
    Run Keyword    Step ${name}

R17e Unmodelled Builtin Result Erases Known Variable
    ${name}    Set Variable    Red
    ${things}    Create List    1    2    3
    ${size}    Get Length    ${things}
    Run Keyword    Step ${name}

R17f Run Keyword Result Of Library Keyword Erases Known Variable
    ${name}    Set Variable    Blue
    ${other}    Run Keyword    Helper Value
    Run Keyword    Step ${name}

R17g User Keyword Returning Runtime Value Erases Known Variable
    ${name}    Set Variable    Red
    ${other}    Return Runtime Value
    Run Keyword    Step ${name}

R17h Called Keyword With Internal Runtime Value Erases Caller Variable
    ${name}    Set Variable    Blue
    Use Runtime Value Inside
    Run Keyword    Step ${name}

R17i Variable File Value Erased By Runtime Value
    ${other}    Get Environment Variable    R12_SAMPLE    fallback
    Run Keyword    ${entries}[0][target]

R17j Evaluate On Branch Dependent Value In Loop
    ${total}    Set Variable    0
    FOR    ${name}    IN    Red    Blue
        IF    '${R12_UNSET}' == 'on'
            ${total}    Evaluate    ${total} + 2
        END
        Run Keyword    Step ${name}
    END

R17k Unassigned Library Keyword Erases Known Variable
    ${name}    Set Variable    Red
    Should Contain    abc    b
    Run Keyword    Step ${name}

R17l Unassigned File Keyword Erases Known Variable
    ${name}    Set Variable    Blue
    Remove File    ${TEMPDIR}/r12_absent.txt
    Run Keyword    Step ${name}

R17m Unresolvable Keyword Call Erases Known Variable
    ${name}    Set Variable    Red
    Nowhere.Absent Helper Keyword    x=1
    Run Keyword    Step ${name}

R17n Wrapped Library Call Erases Known Variable
    ${name}    Set Variable    Blue
    Run Keyword And Ignore Error    Should Contain    abc    b
    Run Keyword    Step ${name}

R18a Item Of Created Dict Held In Created List
    ${entry}    Create Dictionary    target=Step Red
    ${bag}    Create List    ${entry}
    ${first}    Set Variable    ${bag}[0]
    Run Keyword    ${first}[target]

R18b List Item Of Created Dict
    ${names}    Create List    Red    Blue
    ${holder}    Create Dictionary    names=${names}
    ${picked}    Set Variable    ${holder}[names]
    FOR    ${name}    IN    @{picked}
        Run Keyword    Step ${name}
    END

R18c Loop Over Created Dicts In Created List
    ${entry}    Create Dictionary    target=Step Blue
    ${bag}    Create List    ${entry}
    FOR    ${item}    IN    @{bag}
        Run Keyword    ${item}[target]
    END

G01 Runtime Value Assigned After Call
    ${name}    Set Variable    Red
    Run Keyword    Step ${name}
    ${other}    Get Environment Variable    R12_SAMPLE    fallback

G02 Name Assigned After Runtime Value
    ${other}    Get Environment Variable    R12_SAMPLE    fallback
    ${name}    Set Variable    Blue
    Run Keyword    Step ${name}

G03 Literal Call After Runtime Value
    ${other}    Get Environment Variable    R12_SAMPLE    fallback
    Run Keyword    Step Red

G04 Supported Evaluate Then Call
    ${name}    Set Variable    Blue
    ${flag}    Evaluate    isinstance($name, str)
    ${day}    Evaluate    datetime.date.today().isoformat()    modules=datetime
    Run Keyword    Step ${name}

G05 Modelled Collections Result Then Call
    ${name}    Set Variable    Red
    ${d}    Create Dictionary    k=v
    ${keys}    Get Dictionary Keys    ${d}
    Run Keyword    Step ${name}

G06 Known Run Keyword Result In Loop
    FOR    ${name}    IN    Red    Blue
        ${r}    Run Keyword    Step ${name}
    END

G07 Branch Set Variable In Loop Then Call
    FOR    ${name}    IN    Red    Blue
        IF    '${R12_UNSET}' == 'on'
            ${mark}    Set Variable    yes
        END
        Run Keyword    Step ${name}
    END

G08 Branch Evaluate Without Loop
    ${name}    Set Variable    Blue
    ${total}    Set Variable    0
    IF    '${R12_UNSET}' == 'on'
        ${total}    Evaluate    ${total} + 2
        Run Keyword    Step ${name}
    END

G09 Item Of Created Dict
    ${entry}    Create Dictionary    target=Step Blue
    Run Keyword    ${entry}[target]

G10 Variable File Nested Data
    FOR    ${item}    IN    @{entries}
        Run Keyword    ${item}[target]
    END
    FOR    ${name}    IN    @{group}[names]
        Run Keyword    Step ${name}
    END

G11 Branch Picks Created List Then Inner Loop
    ${one}    Create List    Red
    ${two}    Create List    Blue
    FOR    ${pick}    IN    a    b
        IF    '${pick}' == 'a'
            ${names}    Set Variable    ${one}
        ELSE
            ${names}    Set Variable    ${two}
        END
        FOR    ${name}    IN    @{names}
            Run Keyword    Step ${name}
        END
    END

G12 Underscore And Catenate Names
    Run Keyword    Step_Dark_Green
    ${name}    Catenate    Step    Red
    Run Keyword    ${name}
    ${part}    Set Variable    dark_green
    Run Keyword    Step ${part}

G13 Library Keyword From Data Table
    ${row}    Get From Dictionary    ${commands}    first
    Run Keyword    ${row}[0]    @{row}[1:]

G15 Modelled Builtin Calls Keep State
    ${name}    Set Variable    Blue
    Log    a
    Log To Console    b
    Should Be Equal    c    c
    Set Test Variable    ${R12_OTHER}    d
    Run Keyword    Step ${name}

G14 Path Built From Known Values Is Not Dynamic
    ${ok}    Run Keyword And Return Status    ${folder}/${script}    v

*** Keywords ***
Return Runtime Value
    ${v}    Get Environment Variable    R12_SAMPLE    fallback
    RETURN    ${v}

Use Runtime Value Inside
    ${v}    Get Environment Variable    R12_SAMPLE    fallback
    Log    ${v}

Step Red
    [Arguments]    @{a}    &{k}
    No Operation

Step Blue
    [Arguments]    @{a}    &{k}
    No Operation

Step Dark Green
    [Arguments]    @{a}    &{k}
    No Operation
