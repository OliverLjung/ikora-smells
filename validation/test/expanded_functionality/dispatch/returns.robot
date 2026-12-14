*** Settings ***
Library    Collections
Library    String
*** Test Cases ***
Keyword target result builtin convert
    ${x}    Convert To String    Target Exists
    Run Keyword    ${x}

Keyword target strip string
    ${x}    Strip String    ${SPACE}Target Exists${SPACE}
    Run Keyword    ${x}

Keyword target fetch list slice
    @{x}    Create List    Target Exists    Other
    @{y}    Get Slice From List    ${x}    0    1
    Run Keyword    ${y}[0]

Keyword target replace variables
    ${x}    Replace Variables    Target Exists
    Run Keyword    ${x}

Keyword target from tuple unpack
    ${a}    ${b}    Evaluate    ("Target Exists", "Other")
    Run Keyword    ${a}

Keyword target format built in
    ${x}    Format String    {target}    target=Target Exists
    Run Keyword    ${x}

Run keyword if named list
    @{args}    Create List    Target Exists
    Run Keyword If    True    @{args}

For zip strict
    @{a}    Create List    Target Exists
    @{b}    Create List    ignored
    FOR    ${value}    ${z}    IN ZIP    ${a}    ${b}    mode=STRICT
        Run Keyword    ${value}
    END

Keyword call through getattr
    ${x}    Set Variable    target exists
    Run Keyword    ${x.title()}

Expression string replace inline
    Run Keyword    ${{"Target Other".replace("Other", "Exists")}}

*** Keywords ***
Target Exists
    No Operation
Return Direct
    RETURN    Target Exists
Return Argument
    [Arguments]    ${target}
    RETURN    ${target}
Return Conditional
    IF    True
        RETURN    Target Exists
    END
    RETURN    Other
Return With Default
    [Arguments]    ${target}=Target Exists
    RETURN    ${target}
