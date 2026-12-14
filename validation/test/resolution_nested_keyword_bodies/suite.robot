*** Settings ***
Library          Collections
Library          stub_lib.py
Resource         helper.resource

*** Test Cases ***
Q01 Name From A Loop Item Kept After A Runtime Branch That Calls A Path Reader
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${table}    Create Dictionary    first=${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    ${flag}
            ${found}    Read Path    ${table}    first
        ELSE
            ${found}    Set Variable    ${None}
        END
        Run Keyword    ${name}
    END

Q01a Name From A Loop Item Assigned After The Runtime Branch
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${table}    Create Dictionary    first=${steps}
    FOR    ${step}    IN    @{steps}
        ${flag}    Stub Flag
        IF    ${flag}
            ${found}    Read Path    ${table}    first
        ELSE
            ${found}    Set Variable    ${None}
        END
        ${name}    Set Variable    ${step}[keyword]
        Run Keyword    ${name}
    END

Q02 Name From A Loop Item Kept After An Inner Loop That Calls A Path Reader
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${table}    Create Dictionary    first=${steps}
    ${keys}    Create List    first
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        FOR    ${key}    IN    @{keys}
            ${found}    Read Path    ${table}    ${key}
        END
        Run Keyword    ${name}
    END

Q02a Name From A Loop Item Kept After An Inner Loop That Calls A Library Keyword
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${table}    Create Dictionary    first=${steps}
    ${keys}    Create List    first
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        FOR    ${key}    IN    @{keys}
            ${found}    Get From Dictionary    ${table}    ${key}
        END
        Run Keyword    ${name}
    END

*** Keywords ***
Step Red
    No Operation
