*** Settings ***
Library    Collections
Library    String
Library    DateTime
*** Test Cases ***
Python CSV Reader
    ${target}    Evaluate    next(__import__('csv').reader(['Actual Keyword']))[0]
    Run Keyword    ${target}
Python String IO
    ${target}    Evaluate    __import__('io').StringIO('Actual Keyword').read()
    Run Keyword    ${target}
Python Base32 Decode
    ${target}    Evaluate    __import__('base64').b32decode('IFRXI5LBNQQEWZLZO5XXEZA=').decode()
    Run Keyword    ${target}
Python URL Query
    ${target}    Evaluate    __import__('urllib.parse', fromlist=['parse_qs']).parse_qs('target=Actual+Keyword')['target'][0]
    Run Keyword    ${target}
Python Enum Object
    ${target}    Evaluate    __import__('enum').Enum('Choice', {'target':'Actual Keyword'}).target.value
    Run Keyword    ${target}
Python Statistics Index
    ${i}    Evaluate    int(__import__('statistics').mean([0,2]))
    @{targets}    Create List    Wrong Keyword    Actual Keyword
    Run Keyword    ${targets}[${i}]
Python Attrgetter
    ${target}    Evaluate    __import__('operator').attrgetter('name')(__import__('types').SimpleNamespace(name='Actual Keyword'))
    Run Keyword    ${target}
Python Percent Decode
    ${target}    Evaluate    __import__('urllib.parse', fromlist=['unquote']).unquote('Actual%20Keyword')
    Run Keyword    ${target}
Python List Slice Reverse
    ${target}    Evaluate    'drowyeK lautcA'[::-1]
    Run Keyword    ${target}
*** Keywords ***
Actual Keyword
    No Operation
Wrong Keyword
    Fail    Wrong target.
2024-01-02
    No Operation
