*** Settings ***
Library          Collections
Library          stub_lib.py
Resource         helper.resource

*** Test Cases ***
Y01 Name From A Loop Item Kept After A Skip Guard On An Undefined Flag
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        IF    not $flag
            No Operation
            CONTINUE
        END
        Run Keyword    ${name}
    END

Y01a Name From A Loop Item Kept After A Break Guard On An Undefined Flag
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        IF    not $flag
            BREAK
        END
        Run Keyword    ${name}
    END

Y01b Name From A Loop Item Kept After A Read Of An Undefined Flag In A Log
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        Log    ${flag}
        Run Keyword    ${name}
    END

Y02 Name From A Loop Item Kept After A Skip Guard On A Known Flag In A Helper Keyword
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    Run Steps With Guard    ${steps}

Y02a Name From A Loop Item Kept After A Skip Guard On A Flag Passed To A Helper Keyword
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    Run Steps With Flag    ${steps}    ${True}

Y02b Name From A Loop Item Kept In A Helper Keyword Without A Guard
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    Run Steps Without Guard    ${steps}

Y03 Name From A Loop Item Kept After A Skip Guard Before A Branch With The Call
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Set Variable    ${True}
        ${args}    Create Dictionary
        IF    not $flag
            CONTINUE
        END
        IF    True
            ${out}    Run Keyword    ${name}    &{args}
        ELSE
            Run Keyword    ${name}    &{args}
        END
    END

Y03a Name From A Loop Item Kept After A Logging Guard Before A Branch With The Call
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Set Variable    ${True}
        ${args}    Create Dictionary
        IF    not $flag
            Log    skipped
        END
        IF    True
            ${out}    Run Keyword    ${name}    &{args}
        ELSE
            Run Keyword    ${name}    &{args}
        END
    END

Y04 Name From A Loop Item In A List With Two Items After A Skip Guard On A Run Time Flag
    ${one}    Create Dictionary    keyword=Step Red
    ${two}    Create Dictionary    keyword=Step Blue
    ${steps}    Create List    ${one}    ${two}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            CONTINUE
        END
        Run Keyword    ${name}
    END

Y04a Name From A Loop Item In A List With Two Items After A Logging Guard On A Run Time Flag
    ${one}    Create Dictionary    keyword=Step Red
    ${two}    Create Dictionary    keyword=Step Blue
    ${steps}    Create List    ${one}    ${two}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
        END
        Run Keyword    ${name}
    END

X03d Name From A Loop Item Kept After A Branch That Is Never Taken And Calls A Path Reader
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${table}    Create Dictionary    first=${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${is_text}    Set Variable    ${False}
        IF    ${is_text}
            ${out}    Read Path    ${table}    first
        ELSE
            ${out}    Set Variable    ${None}
        END
        Run Keyword    ${name}
    END

*** Keywords ***
Step Red
    No Operation

Step Blue
    No Operation

Step Arg
    [Arguments]    ${value}=0
    No Operation

Run Steps With Guard
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Set Variable    ${True}
        IF    not $flag
            CONTINUE
        END
        Run Keyword    ${name}
    END

Run Steps With Flag
    [Arguments]    ${steps}    ${flag}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        IF    not $flag
            CONTINUE
        END
        Run Keyword    ${name}
    END

Run Steps Without Guard
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        Run Keyword    ${name}
    END
